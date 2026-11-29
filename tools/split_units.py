"""按词序切分单元（推断），所有词标 unit_inferred=true。"""
import json, pathlib

BK = {
 "BJ-3A": [("Unit One Hello, New Friends!", 0, 19), ("Unit Two Numbers Around Us", 20, 45),
           ("Unit Three Lovely Animals", 46, 72), ("Unit Five I Can Do Many Things", 73, 100),
           ("Unit Six Colours, Colours", 101, 127), ("Unit Seven Meet My Family", 128, 156)],
 "BJ-3B": [("Unit One Keep Things in Order", 0, 23), ("Unit Two Get to Know the Weather", 24, 46),
           ("Unit Three Seasons in My Eyes", 47, 71), ("Unit Five This Is My Day", 72, 95),
           ("Unit Six Get to Know My Week", 96, 120), ("Unit Seven My Favourite Food", 121, 143)],
 "BJ-4A": [("Unit One Share and Care", 0, 17), ("Unit Two Be Good Friends", 18, 39),
           ("Unit Three Be a Nice Person", 40, 64), ("Unit Five Enjoy Eating", 65, 92),
           ("Unit Six Get Close to Nature", 93, 114), ("Unit Seven Be Together", 115, 133)],
 "BJ-5A": [("Unit One My Favourite Things", 0, 19), ("Unit Two Traditional Festivals and Culture", 20, 50),
           ("Unit Three Grow up in Labour", 51, 78), ("Unit Five Travel Around China", 79, 107),
           ("Unit Six Our World", 108, 139), ("Unit Seven Sports Around the World", 140, 168)],
 "BJ-6A": [("Unit One A Wonderful Summer Holiday", 0, 17), ("Unit Two Stay Safe and Healthy", 18, 48),
           ("Unit Three Technology and Our Lives", 49, 73), ("Unit Five Famous People", 74, 112),
           ("Unit Six Our Clothes", 113, 127), ("Unit Seven The Chinese Zodiac", 128, 147)],
}
TITLES_4B = {"Unit One｜推断（页面首个 Unit 标记前）": "Unit One My Hobbies",
             "Unit Two｜第二单元": "Unit Two Keep Safe", "Unit Three｜第三单元": "Unit Three Do Sports",
             "Unit Five｜第五单元": "Unit Five Celebrate Special Holidays",
             "Unit Six｜第六单元": "Unit Six Enjoy a Happy Life",
             "Unit Seven｜第七单元": "Unit Seven Welcome to Our Community"}

for code, specs in BK.items():
    p = pathlib.Path(f"wordbank/{code}.json"); d = json.loads(p.read_text(encoding="utf-8"))
    ws = [w for u in d["units"] for w in u["words"]]
    units = []
    for i, (title, a, b) in enumerate(specs, 1):
        seq = ws[a:b+1]
        for w in seq:
            w["unit"] = i
            w["id"] = f"{code}-u{i}-{w['word'].lower()}"
            w["unit_inferred"] = True
        units.append({"unit": i, "title": title, "words": seq})
        print(code, i, title, len(seq), seq[0]['word'] if seq else '-', '→', seq[-1]['word'] if seq else '-')
    d["units"] = units
    d["_note"] = d["_note"] + " 单元按词序+单元标题推断切分（unit_inferred=true），非教材原标注。"
    p.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")

p = pathlib.Path("wordbank/BJ-4B.json"); d = json.loads(p.read_text(encoding="utf-8"))
for u in d["units"]:
    if u["title"] in TITLES_4B:
        u["title"] = TITLES_4B[u["title"]]
p.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
print("4B titles updated")
