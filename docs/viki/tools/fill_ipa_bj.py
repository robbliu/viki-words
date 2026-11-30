import json, re, time, pathlib, urllib.request, urllib.error

UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
CACHE = pathlib.Path("wordbank/raw/dict_cache.json")
cache = json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else {}


def lookup(word):
    key = word.lower()
    if key in cache:
        return cache[key]
    url = "https://api.dictionaryapi.dev/api/v2/entries/en/" + urllib.parse.quote(key)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            data = json.loads(r.read().decode("utf-8"))
        res = {"ok": True, "phonetics": data[0].get("phonetics", []), "meanings": [
            {"pos": m.get("partOfSpeech"), "def": (m.get("definitions") or [{}])[0].get("definition")}
            for m in data[0].get("meanings", [])]}
    except Exception as e:
        res = {"ok": False, "err": str(e)}
    cache[key] = res
    time.sleep(0.12)
    return res


def pick_ipa(pt):
    uk = us = ""
    for p in pt:
        t = (p.get("text") or "").strip()
        if not t:
            continue
        if p.get("audio", "").endswith("-uk.mp3") and not uk:
            uk = t
        elif p.get("audio", "").endswith("-us.mp3") and not us:
            us = t
        if not uk and not us and t:
            uk = us = t
    return uk, us


for book in ["BJ-1A", "BJ-3A"]:
    items = json.load(open(f"wordbank/raw/{book}.json", encoding="utf-8"))
    out = []
    for i, it in enumerate(items, 1):
        w = re.sub(r"\xa0", " ", it["word"]).strip()
        phrase = bool(re.search(r"[^A-Za-z' -]", w)) or (" " in w.strip())
        ipa_uk = ipa_us = ""
        pos = ""
        en_def = ""
        if not phrase:
            r = lookup(w.strip("."))
            if r.get("ok"):
                ipa_uk, ipa_us = pick_ipa(r["phonetics"])
                m = r["meanings"][0]
                pos, en_def = m.get("pos") or "", m.get("def") or ""
        out.append({
            "id": f"{book}-u0-{i:03d}",
            "word": w,
            "cn": it["cn"],
            "ipa": ipa_uk,
            "ipa_us": ipa_us,
            "pos": pos,
            "en_def": en_def,
            "phrase": phrase,
            "needs_review": (not phrase) and not ipa_uk,
        })
    path = pathlib.Path(f"wordbank/draft/{book}.json")
    json.dump(out, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    miss = [x["word"] for x in out if x["needs_review"]]
    phr = [x["word"] for x in out if x["phrase"]]
    print(book, "total", len(out), "phrases", len(phr), "no_ipa", len(miss))
    if miss:
        print("  no_ipa:", miss[:12])
    if phr:
        print("  phrases:", phr[:12])

CACHE.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")
