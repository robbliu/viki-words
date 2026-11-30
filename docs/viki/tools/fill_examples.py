"""用 Youdao 双语例句回填 example_en / example_cn（非教材原句）。"""
import json, re, time, pathlib, urllib.parse, urllib.request

UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
D = pathlib.Path("wordbank")
CACHE = D / "raw/youdao_sent.json"
cache = json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else {}


def fetch(word):
    key = re.sub(r"[!?.,]", "", word).lower().strip()
    if key in cache:
        return cache[key]
    url = "https://dict.youdao.com/jsonapi?q=" + urllib.parse.quote(key)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            data = json.loads(r.read().decode("utf-8"))
        pairs = ((data.get("blng_sents_part") or {}).get("sentence-pair") or [])
        out = []
        for p in pairs[:3]:
            en = (p.get("sentence") or "").strip()
            cn = (p.get("sentence-translation") or "").strip()
            if en and cn:
                out.append([en, cn])
        res = {"ok": bool(out), "pairs": out}
    except Exception as e:
        res = {"ok": False, "pairs": [], "err": str(e)}
    cache[key] = res
    time.sleep(0.15)
    return res


def simple(en):
    # 只要一句、长度适中、以句号/问号/叹号结尾
    if len(en) > 70 or en.count(" ") > 12:
        return False
    return bool(re.search(r"[.!?]$", en))


for book in ["BJ-1A", "BJ-3A"]:
    p = D / f"{book}.json"
    d = json.loads(p.read_text(encoding="utf-8"))
    filled = 0
    for w in d["units"][0]["words"]:
        r = fetch(w["word"])
        chosen = None
        for en, cn in r.get("pairs", []):
            if simple(en):
                chosen = (en, cn)
                break
        if not chosen and r.get("pairs"):
            chosen = tuple(r["pairs"][0])
        if chosen:
            w["example_en"], w["example_cn"] = chosen[0], chosen[1]
            filled += 1
    # 音标里若带括号变体，去掉括号部分求稳（仅示例：/jɔː(r)/ 保留）
    p.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
    no = [w["word"] for w in d["units"][0]["words"] if not w["example_en"]]
    print(book, "filled", filled, "of", len(d["units"][0]["words"]), "no_example", no[:10])

CACHE.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")
