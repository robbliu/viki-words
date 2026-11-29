"""按页面内的 Unit 标记重建北京版词表，保留单元分组；音标/词性/例句取自缓存与 CMU 兜底。"""
import json, re, html, pathlib, eng_to_ipa as ipa

D = pathlib.Path("wordbank"); RAW = D / "raw"
REG = {b["code"]: b for b in json.loads((D / "registry.json").read_text(encoding="utf-8"))["books"]}
CACHE = json.loads((RAW / "youdao_cache.json").read_text(encoding="utf-8"))
POS = {"n": "n.", "v": "v.", "adj": "adj.", "adv": "adv.", "pron": "pron.", "prep": "prep.",
       "conj": "conj.", "det": "det.", "art": "art.", "num": "num.", "int": "int.",
       "interj": "int.", "aux": "aux.", "abbr": "abbr."}
MARK = re.compile(r"^(Unit\s+\w+(?:\s+.*)?|Reading for Pleasure|Word List\s*\(\d+\)|Revision\s+\w+.*)$", re.I)
SKIP = re.compile(r"^(Picture Dictionary|单词表|Vocabulary)$", re.I)


def strip_tags(s):
    s = re.sub(r"<[^>]+>", "", s)
    return html.unescape(s).replace("\u00a0", " ").replace("&nbsp;", " ").strip()


def items_of(code):
    page = (RAW / f"{code}.html").read_text(encoding="utf-8")
    ens = [strip_tags(x) for x in re.findall(r'<p class="en"[^>]*>(.*?)</p>', page, re.S)]
    cns = [strip_tags(x) for x in re.findall(r'<p class="cn"[^>]*>(.*?)</p>', page, re.S)]
    phs = [strip_tags(x) for x in re.findall(r'class="phonetic"[^>]*>(.*?)</div>', page, re.S)]
    out = []
    for i, w in enumerate(ens):
        if not w:
            continue
        cn = cns[i] if i < len(cns) else ""
        out.append({"word": w, "cn": [x.strip() for x in re.split(r"[；;，]", cn) if x.strip()],
                    "cn_full": cn, "iph": phs[i] if i < len(phs) else ""})
    return out


def lookup(word):
    key = re.sub(r"[!?.,]", "", word).lower().strip()
    r = CACHE.get(key) or {}
    text = " ".join(str(t) for t in (r.get("trs") or []))
    pos = r.get("pos") or ""
    if not pos:
        m = re.search(r"([a-zA-Z]{1,6})\.\s", text)
        pos = POS.get(m.group(1).lower(), "") if m else ""
    return r, pos


def cmu(word):
    try:
        if len(word.split()) == 1:
            c = ipa.convert(word, stress_marks=True)
            return "" if (not c or c == word.lower() or "*" in c) else c
        parts = []
        for tok in re.split(r"\s+", word):
            tok = re.sub(r"[^A-Za-z'-]", "", tok)
            if not tok:
                continue
            c = ipa.convert(tok, stress_marks=True)
            if not c or c == tok.lower() or "*" in c:
                return ""
            parts.append(c)
        return " ".join(parts)
    except Exception:
        return ""


def build(code):
    its = items_of(code)
    units, cur, n = [], None, 0
    for it in its:
        raw_w = it["word"].strip()
        if SKIP.match(raw_w):
            continue
        if MARK.match(raw_w):
            n += 1
            title = re.sub(r"\s+", " ", raw_w)
            if it["cn"]:
                title = f"{title}｜{'；'.join(it['cn'])[:28]}"
            cur = {"unit": n, "title": title, "words": []}
            units.append(cur)
            continue
        w = re.sub(r"!", "", raw_w).strip()
        w = re.sub(r"\s*\.{3,}\s*", " ... ", w)
        w = re.sub(r"\(\s*(\d)\s*\)", r"(\1)", w)
        if not w or not re.match(r"^[A-Za-z][A-Za-z' .\-()]*$", w):
            continue
        if len(w.split()) >= 6:
            continue
        if cur is None:
            n = 1
            cur = {"unit": 1, "title": "全册", "words": []}
            units.append(cur)
        if any(x["word"].lower() == w.lower() for x in cur["words"]):
            continue
        r, pos = lookup(w)
        uk = r.get("uk") or ""
        if not uk and it["iph"]:
            uk = it["iph"].strip("/ ")
        source = "youdao" if uk else ""
        if not uk:
            uk = cmu(w); source = "cmu" if uk else ""
        sent = ""
        for en, cn in (r.get("pairs") or []):
            if len(en) <= 70 and en.count(" ") <= 12 and re.search(r"[.!?]$", en):
                sent, sent_cn = en, cn
                break
        else:
            sent, sent_cn = "", ""
        cur["words"].append({
            "id": f"{code}-u{cur['unit']}-{re.sub(r'[()]', '', w).lower().strip()}",
            "word": w, "ipa": f"/{uk}/" if uk else "", "ipa_us": f"/{r.get('us')}/" if r.get("us") else "",
            "pos": pos or ("phr." if len(w.split()) > 1 else ""),
            "cn": it["cn"] or [w], "example_en": sent, "example_cn": sent_cn,
            "syllable": "", "unit": cur["unit"], "ipa_source": source, "source": "yyld"})

    b = REG[code]
    d = {"schema_version": "1.0",
         "book": {"code": code, "publisher": b["publisher"], "grade": b["grade"], "term": b["term"],
                  "level": b["level"], "year": b["year"],
                  "title": f"{b['grade']}年级{'上' if b['term'] == 1 else '下'}"},
         "units": units,
         "_note": "源：英语朗读宝 bjb_danci 页面（含 Unit 标记，已据此分组）+ Youdao jsonapi 补音标/词性/例句；词典无词条时用 CMU 词典按词拼读（ipa_source=cmu）。"}
    (D / f"{code}.json").write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
    total = sum(len(u["words"]) for u in units)
    miss_ipa = sum(1 for u in units for w in u["words"] if not w["ipa"])
    return f"{code} 册数{len(units)} 词{total} 缺音标{miss_ipa}"


for code in sorted(REG):
    if not code.startswith("BJ"):
        continue
    if (RAW / f"{code}.html").exists():
        print(build(code))
