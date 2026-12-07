import json
for code in ("BJ-3B",):
    d=json.load(open(f"wordbank/{code}.json",encoding="utf-8"))
    print(code, d["book"]["title"])
    for u in d["units"]:
        for w in u["words"]:
            ex=w["example_en"].split("\n")[0]
            print(f"{u['unit']}\t{w['word']}\t{w['pos']}\t{ex}\tCN={'/'.join(w['cn'][:2])}\tF={bool(w.get('form'))}/{bool(w.get('collocation'))}/{bool(w.get('confusable'))}")
