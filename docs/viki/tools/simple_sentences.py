"""为北京版词表生成小学低段可读的简单例句（模板 + 人工特例表）。"""
import json, pathlib, re

VOWEL = "aeiou"
IRREG_AN = ("hour", "honest", "honor")


def art(w):
    lw = w.lower()
    if lw.startswith(("uni", "use", "usu", "eu", "one", "once", "onc")):
        return "a"
    if lw.startswith(IRREG_AN):
        return "an"
    return "an" if lw[0] in VOWEL else "a"


def classify(w):
    pos = (w.get("pos") or "").replace(" ", "")
    word = w["word"]
    if len(word.split()) > 1 or "..." in word:
        return "phrase"
    if pos.startswith("n."):
        return "noun"
    if pos.startswith("v.") or pos.startswith("modal"):
        return "verb"
    if pos.startswith("adj."):
        return "adj"
    if pos.startswith("adv."):
        return "adv"
    if pos.startswith("int."):
        return "interj"
    if pos.startswith(("pron.", "det.", "conj.", "prep.", "art.")):
        return "func"
    return "func"


# 人工特例：单词 -> (英文句, 中文句)
SPECIAL = {
    "Good morning": ("Good morning, Miss Li!", "早上好，李老师！"),
    "Nice to meet you": ("Nice to meet you, Tom!", "很高兴认识你，汤姆！"),
    "Happy Chinese New Year": ("Happy Chinese New Year!", "春节快乐！"),
    "jiaozi": ("I like jiaozi very much.", "我很喜欢吃饺子。"),
    "boys": ("The boys are playing football.", "男孩们在踢足球。"),
    "girls": ("The girls are singing.", "女孩们在唱歌。"),
    "ears": ("I have two ears.", "我有两只耳朵。"),
    "eyes": ("My eyes are big.", "我的眼睛很大。"),
    "Hello": ("Hello, I am Viki.", "你好，我是 Viki。"),
    "Hi": ("Hi, Mum!", "嗨，妈妈！"),
    "Bye": ("Bye, see you tomorrow!", "再见，明天见！"),
}


def make(w):
    word = w["word"]
    cn = (w["cn"] or [""])[0]
    if word in SPECIAL:
        return SPECIAL[word]
    kind = classify(w)
    if kind == "noun":
        if word.lower().endswith("s") and not word.lower().endswith(("ss", "us", "is")):
            return (f"Look at the {word}.", f"看这些{cn}。")
        return (f"This is {art(word)} {word}.", f"这是{cn}。")
    if kind == "verb":
        return (f"I {word} every day.", f"我每天{cn}。")
    if kind == "adj":
        return (f"The cat is {word}.", f"这只猫很{cn}。")
    if kind == "adv":
        return (f"Please do it {word}.", f"请{cn}做。")
    if kind == "interj":
        return (f"{word}!", f"{cn}！")
    if kind == "phrase":
        if "..." in word:
            base = word.replace("...", "it")
            return (f"Let's {base}.", f"我们来{cn}。")
        return (f"Let's {word}.", f"我们来{cn}。")
    return (f"I know the word {word}.", f"我认识 {word} 这个词。")


changed = 0
for p in sorted(pathlib.Path("wordbank").glob("BJ-*.json")):
    d = json.loads(p.read_text(encoding="utf-8"))
    for u in d["units"]:
        for w in u["words"]:
            en, zh = make(w)
            w["example_en"], w["example_cn"] = en, zh
            w["example_source"] = "template" if w["word"] not in SPECIAL else "manual"
            changed += 1
        p.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
print("sentences", changed)
