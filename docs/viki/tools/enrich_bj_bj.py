"""北京版词表补全：语料来自朗读宝抓取，音标/词性/例句取自 Youdao jsonapi。"""
import json, re, time, pathlib, urllib.parse, urllib.request

UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
D = pathlib.Path("wordbank")
CACHE = D / "raw/youdao_cache.json"
cache = json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else {}

POS_MAP = {
    "n": "n.", "v": "v.", "adj": "adj.", "adv": "adv.", "int": "int.", "pron": "pron.",
    "prep": "prep.", "conj": "conj.", "det": "det.", "num": "num.", "art": "art.",
    "aux": "aux.", "abbr": "abbr.", "phr": "phr.", "phrase": "phr.", "modal": "modal v.",
}
POS_KEYS = list(POS_MAP.keys())


def norm_pos(raw):
    raw = (raw or "").strip().lower().rstrip(".")
    for k in sorted(POS_MAP, key=len, reverse=True):
        if raw == k:
            return POS_MAP[k]
    return ""


def query(word):
    key = re.sub(r"[!?.,]", "", word).lower().strip()
    if key in cache:
        return fix_pos(cache[key])
    url = "https://dict.youdao.com/jsonapi?q=" + urllib.parse.quote(key)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            data = json.loads(r.read().decode("utf-8"))
        ec = (data.get("ec") or {}).get("word") or []
        simple = (data.get("simple") or {}).get("word") or []
        src = ec[0] if ec else (simple[0] if simple else {})
        res = {
            "ok": bool(src),
            "uk": (src.get("ukphone") or "").strip(),
            "us": (src.get("usphone") or "").strip(),
            "pos": "",
            "trs": [t.get("tr", [{}])[0].get("l", {}).get("i", [""])[0]
                    for t in (src.get("trs") or [])][:3],
        }
        mp = (src.get("multiPhone") or {})
        uk_list = mp.get("uk") or []
        if uk_list and uk_list[0].get("pos"):
            res["pos"] = norm_pos(uk_list[0]["pos"][0])
        elif src.get("trs"):
            res["pos"] = norm_pos(str(src["trs"][0].get("pos", "")))
        if not res["pos"] and res["trs"]:
            m = re.match(r"\s*([a-zA-Z]+)\.", res["trs"][0])
            if m:
                res["pos"] = norm_pos(m.group(1))
        if not res["uk"] and uk_list:
            res["uk"] = (uk_list[0].get("phone") or "").strip()
    except Exception as e:
        res = {"ok": False, "err": str(e)}
    cache[key] = res
    res = fix_pos(res)
    time.sleep(0.15)
    return res


def fix_pos(res):
    if res.get("pos") or not res.get("trs"):
        return res
    m = re.match(r"\s*([a-zA-Z]+)\.", res["trs"][0])
    if m:
        res["pos"] = norm_pos(m.group(1))
    return res


def clean_ipa(p):
    """'jɔː(r); jə(r)' -> '/jɔː(r)/'"""
    p = (p or "").replace(";", ",").split(",")[0].strip()
    p = p.strip("[]")
    if not p:
        return ""
    return p if p.startswith("/") else f"/{p}/"


def clean_cn(s):
    s = re.sub(r"\s+", "", s)
    return [x for x in re.split(r"[；;、]", s) if x] or [s]


for book, title in [("BJ-1A", "全册"), ("BJ-3A", "全册")]:
    raw = json.loads((D / "raw" / f"{book}.json").read_text(encoding="utf-8"))
    words = []
    for it in raw:
        w = re.sub(r"\xa0", " ", it["word"]).strip()
        if w.lower().replace(" ", "") in ("picturedictionary",):
            continue
        r = query(w)
        ipa = clean_ipa(r.get("uk")) or clean_ipa(r.get("us"))
        words.append({
            "word": w,
            "ipa": ipa,
            "ipa_us": clean_ipa(r.get("us")),
            "pos": r.get("pos") or ("phr." if " " in w or not re.match(r"^[A-Za-z'-]+$", w) else ""),
            "cn": clean_cn(it["cn"]),
            "needs_review": not ipa or not r.get("pos"),
        })
    # 生成 schema 1.0
    registry = json.loads((D / "registry.json").read_text(encoding="utf-8"))
    meta = next(b for b in registry["books"] if b["code"] == book)
    units_words = []
    for i, w in enumerate(words, 1):
        units_words.append({
            "id": f"{book}-u1-{w['word'].lower()}",
            "word": w["word"],
            "ipa": w["ipa"] or "",
            "ipa_us": w["ipa_us"] or "",
            "pos": w["pos"] or "",
            "cn": w["cn"],
            "example_en": "",
            "example_cn": "",
            "syllable": "",
            "image": "",
            "audio_uk": "",
            "audio_us": "",
            "tags": [book, meta["level"]],
        })
    out = {
        "schema_version": "1.0",
        "_note": "词表取自英语朗读宝按册页面（2024 秋新版），音标/词性由 Youdao jsonapi 回填；单元划分待按教材目录细分，暂按全册 unit=1。",
        "book": {k: meta[k] for k in ("code", "publisher", "grade", "term", "level")} | {"year": meta.get("year", 2024), "note_type": "Viki Words Basic"},
        "units": [{"unit": 1, "title": title, "words": units_words}],
    }
    (D / f"{book}.json").write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    miss = [w["word"] for w in words if w["needs_review"]]
    print(book, "words", len(words), "needs_review", len(miss), miss[:20])

CACHE.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")
