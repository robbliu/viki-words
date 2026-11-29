"""按册抓取北京版词表 -> wordbank/BJ-xX.json（音标/词性走 Youdao，例句走双语例句）。"""
import json, re, sys, time, pathlib, urllib.parse, urllib.request, html
from concurrent.futures import ThreadPoolExecutor

UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
BASE = "https://yyld.51jiaoxi.com/{slug}/bjb_danci.html"
SLUG = {"BJ-1A": "yishang", "BJ-1B": "yixia", "BJ-2A": "ershang", "BJ-2B": "erxia",
        "BJ-3A": "sanshang", "BJ-3B": "sanxia", "BJ-4A": "sishang", "BJ-4B": "sixia",
        "BJ-5A": "wushang", "BJ-5B": "wuxia", "BJ-6A": "liushang", "BJ-6B": "liuxia"}
D = pathlib.Path("wordbank")
RAW = D / "raw"
RAW.mkdir(exist_ok=True)
REG = json.loads((D / "registry.json").read_text(encoding="utf-8"))
BOOKS = {b["code"]: b for b in REG["books"]}
IPA_CACHE = RAW / "youdao_cache.json"
SENT_CACHE = RAW / "youdao_sent.json"
ipa_cache = json.loads(IPA_CACHE.read_text(encoding="utf-8")) if IPA_CACHE.exists() else {}
sent_cache = json.loads(SENT_CACHE.read_text(encoding="utf-8")) if SENT_CACHE.exists() else {}

POS_MAP = {"n": "n.", "v": "v.", "adj": "adj.", "adv": "adv.", "pron": "pron.", "prep": "prep.",
           "conj": "conj.", "det": "det.", "art": "art.", "num": "num.", "int": "int.",
           "interj": "int.", "aux": "aux.", "modal": "modal v.", "abbr": "abbr."}


def strip_tags(s):
    s = re.sub(r"<[^>]+>", "", s)
    return html.unescape(s.replace("&nbsp;", " ")).strip()


def parse_page(code):
    slug = SLUG[code]
    url = BASE.format(slug=slug)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=25) as r:
            page = r.read().decode("utf-8", "ignore")
    except Exception as e:
        return code, None, str(e)
    (RAW / f"{code}.html").write_text(page, encoding="utf-8")
    ens = [strip_tags(x) for x in re.findall(r'<p class="en"[^>]*>(.*?)</p>', page, re.S)]
    cns = [strip_tags(x) for x in re.findall(r'<p class="cn"[^>]*>(.*?)</p>', page, re.S)]
    phs = [strip_tags(x) for x in re.findall(r'class="phonetic"[^>]*>(.*?)</div>', page, re.S)]
    out = []
    for i, w in enumerate(ens):
        if not w:
            continue
        cn = cns[i] if i < len(cns) else ""
        out.append({"word": w,
                    "cn": [x.strip() for x in re.split(r"[；;，]", cn) if x.strip()],
                    "iph": phs[i] if i < len(phs) else ""})
    return code, out, None


def clean_name(w):
    w = re.sub(r"[!?]", "", w).strip()
    w = w.rstrip(",").strip()
    return w


def youdao(word):
    key = re.sub(r"[!?.,]", "", word).lower().strip()
    if key in ipa_cache:
        r = dict(ipa_cache[key])
        if not r.get("pos") and r.get("trs"):
            m = re.match(r"\s*([a-zA-Z]+)\.", r["trs"][0])
            if m:
                r["pos"] = POS_MAP.get(m.group(1).lower(), m.group(1) + ".")
        return r
    url = "https://dict.youdao.com/jsonapi?q=" + urllib.parse.quote(key)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    res = {"ok": False, "uk": "", "us": "", "pos": "", "trs": []}
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            data = json.loads(r.read().decode("utf-8"))
        for node in ("ec", "simple"):
            arr = (data.get(node) or {}).get("word") or []
            if arr:
                w0 = arr[0]
                uk = w0.get("ukphone") or ""
                us = w0.get("usphone") or ""
                if not uk:
                    mp = (w0.get("phone") or w0.get("multiPhone") or {})
                    uk = (mp.get("uk") or [{}])[0].get("phone", "") if mp.get("uk") else ""
                trs = []
                for t in (w0.get("trs") or []):
                    tr = t.get("tr") or ""
                    if isinstance(tr, list):
                        tr = " ".join(str(x) for x in tr)
                    trs.append(str(tr))
                pos = ""
                if w0.get("pos"):
                    pos = POS_MAP.get(str(w0["pos"]).lower(), str(w0["pos"]) + ".")
                elif trs and re.match(r"^\s*[a-zA-Z]+\.", trs[0]):
                    m = re.match(r"\s*([a-zA-Z]+)\.", trs[0])
                    pos = POS_MAP.get(m.group(1).lower(), m.group(1) + ".") if m else ""
                res = {"ok": bool(uk), "uk": uk, "us": us or uk, "pos": pos, "trs": trs[:3]}
                break
        pairs = ((data.get("blng_sents_part") or {}).get("sentence-pair") or [])
        sent = []
        for p in pairs[:3]:
            en = (p.get("sentence") or "").strip()
            cn = (p.get("sentence-translation") or "").strip()
            if en and cn:
                sent.append([en, cn])
        res["pairs"] = sent
    except Exception as e:
        res["err"] = str(e)
    ipa_cache[key] = {k: v for k, v in res.items() if k != "pairs"}
    return res


def pick_sentence(pairs):
    for en, cn in pairs or []:
        if len(en) <= 70 and en.count(" ") <= 12 and re.search(r"[.!?]$", en):
            return en, cn
    if pairs:
        return tuple(pairs[0])
    return None


def build(code):
    c, items, err = parse_page(code)
    if err or not items:
        return code, 0, f"FETCH_FAIL {err}"
    words, dropped, seen = [], [], set()
    for it in items:
        w = clean_name(it["word"])
        if w.lower().replace(" ", "") in ("picturedictionary", ""):
            continue
        if not re.match(r"^[A-Za-z][A-Za-z' .\-]*$", w):
            dropped.append((it["word"], "字符非法"))
            continue
        if len(w.split()) >= 5:
            dropped.append((it["word"], "长句"))
            continue
        if w.lower() in seen:
            dropped.append((it["word"], "册内重复"))
            continue
        seen.add(w.lower())
        words.append({"w": w, "cn": it["cn"] or [w], "iph": it["iph"], "pos": ""})

    def enrich(item):
        r = youdao(item["w"])
        uk = r.get("uk") or ""
        iph = item["iph"]
        if not uk and iph:
            uk = iph.strip("/")
        ipa = f"/{uk}/" if uk else ""
        item["ipa"] = re.sub(r"/{2,}", "/", ipa)
        item["ipa_us"] = f"/{r.get('us')}/" if r.get("us") else ""
        item["pos"] = r.get("pos") or ""
        s = pick_sentence(r.get("pairs"))
        item["ex_en"] = s[0] if s else ""
        item["ex_cn"] = s[1] if s else ""
        return item

    with ThreadPoolExecutor(max_workers=6) as ex:
        list(ex.map(enrich, words))

    b = BOOKS[code]
    out = {"schema_version": "1.0",
           "book": {"code": code, "publisher": b["publisher"], "grade": b["grade"],
                    "term": b["term"], "level": b["level"], "year": b["year"],
                    "title": f"{b['grade']}年级{'上' if b['term'] == 1 else '下'}"},
           "units": [{"unit": 1, "title": "全册", "words": [
               {"id": f"{code}-u1-{w['w'].lower()}", "word": w["w"], "ipa": w["ipa"] or "",
                "ipa_us": w["ipa_us"], "pos": w["pos"] or "", "cn": w["cn"],
                "example_en": w["ex_en"], "example_cn": w["ex_cn"], "syllable": "",
                "unit": 1, "source": "yyld+Youdao"} for w in words] }],
           "_note": f"源：英语朗读宝 {SLUG[code]} 页面 + Youdao jsonapi（音标/词性/例句）。单元分组缺失，暂全册 unit=1。",
           "_dropped": [{"word": a, "reason": b2} for a, b2 in dropped]}
    (D / f"{code}.json").write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    miss_ipa = sum(1 for w in words if not w["ipa"])
    miss_pos = sum(1 for w in words if not w["pos"])
    miss_ex = sum(1 for w in words if not w["ex_en"])
    return code, len(words), f"ipa缺{miss_ipa} pos缺{miss_pos} 例句缺{miss_ex} 剔除{len(dropped)}"


codes = sys.argv[1:] or [c for c in SLUG if c not in ("BJ-1A", "BJ-3A")]
res = []
for code in codes:
    try:
        res.append(build(code))
    except Exception as e:
        res.append((code, 0, f"ERR {e}"))
for code, n, msg in res:
    print(code, n, msg)
IPA_CACHE.write_text(json.dumps(ipa_cache, ensure_ascii=False), encoding="utf-8")
