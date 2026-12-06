#!/usr/bin/env python3
"""生成卡片背面「词形」字段（note 第 14 字段）。

用法：
  python3 tools/viki_wordforms/gen_forms.py --dry           # 只出报告与抽样，不写文件
  python3 tools/viki_wordforms/gen_forms.py --write         # 回填 docs/viki/wordbank/*.json 的 form 键
  python3 tools/viki_wordforms/gen_forms.py --dry --sample 40

口径：
- 只处理单词；词组（Good morning）跳过。
- 按 pos 决定要哪些变位：n.→复数；v./aux.→三单/过去式/现在分词；adj./adv.→比较级/最高级；
  多词性（n./v.）取并集。
- 规则变位 + 不规则表；规则算不出来的（本身已是复数形式、专有名词、缩写）写进 review 列表，不出字段。
"""
import argparse, glob, json, os, re

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
WB = os.path.join(ROOT, "docs/viki/wordbank")
SINGLE = re.compile(r"^[a-z][a-z'-]*$")
VOWELS = "aeiou"

PLURAL_IRR = {
    "man": "men", "woman": "women", "child": "children", "foot": "feet", "tooth": "teeth",
    "mouse": "mice", "goose": "geese", "person": "people", "sheep": "sheep", "fish": "fish",
    "deer": "deer", "knife": "knives", "wife": "wives", "leaf": "leaves", "life": "lives",
    "half": "halves", "shelf": "shelves", "wolf": "wolves", "thief": "thieves",
    "potato": "potatoes", "tomato": "tomatoes", "hero": "heroes", "photo": "photos",
    "piano": "pianos", "radio": "radios", "zoo": "zoos", "bus": "buses", "box": "boxes",
    "class": "classes", "glass": "glasses", "dress": "dresses", "watch": "watches",
    "brush": "brushes", "dish": "dishes", "peach": "peaches", "sandwich": "sandwiches",
    "baby": "babies", "city": "cities", "family": "families", "party": "parties",
    "story": "stories", "lady": "ladies", "country": "countries", "library": "libraries",
    "dictionary": "dictionaries", "strawberry": "strawberries", "toy": "toys", "day": "days",
    "boy": "boys", "key": "keys", "monkey": "monkeys", "holiday": "holidays",
}
THIRD_IRR = {"be": "is", "have": "has", "do": "does", "go": "goes", "say": "says"}
PAST_IRR = {
    "be": "was", "have": "had", "do": "did", "go": "went", "see": "saw", "eat": "ate",
    "drink": "drank", "run": "ran", "come": "came", "get": "got", "give": "gave",
    "take": "took", "make": "made", "say": "said", "tell": "told", "think": "thought",
    "buy": "bought", "bring": "brought", "teach": "taught", "catch": "caught",
    "find": "found", "feel": "felt", "keep": "kept", "sleep": "slept", "sweep": "swept",
    "sing": "sang", "swim": "swam", "sit": "sat", "stand": "stood",
    "understand": "understood", "read": "read", "write": "wrote", "ride": "rode",
    "drive": "drove", "fly": "flew", "draw": "drew", "grow": "grew", "know": "knew",
    "throw": "threw", "wear": "wore", "speak": "spoke", "break": "broke", "choose": "chose",
    "begin": "began", "wake": "woke", "win": "won", "lose": "lost", "meet": "met",
    "put": "put", "cut": "cut", "let": "let", "hit": "hit", "cost": "cost", "hurt": "hurt",
    "shut": "shut", "set": "set", "sell": "sold", "build": "built", "send": "sent",
    "spend": "spent", "lend": "lent", "hear": "heard", "hold": "held", "leave": "left",
    "mean": "meant", "pay": "paid", "smell": "smelt", "light": "lit", "fall": "fell",
    "forget": "forgot", "hide": "hid", "lie": "lay", "may": "might", "can": "could",
    "will": "would", "shall": "should", "must": "must",
    "bear": "bore", "beat": "beat", "blow": "blew", "burn": "burnt", "deal": "dealt",
    "dig": "dug", "feed": "fed", "fight": "fought", "freeze": "froze", "hang": "hung",
    "lead": "led", "ring": "rang", "rise": "rose", "shake": "shook", "shine": "shone",
    "show": "showed", "sink": "sank", "spread": "spread", "steal": "stole",
    "stick": "stuck", "strike": "struck", "weep": "wept", "bend": "bent", "lay": "laid",
    "seek": "sought", "swing": "swung", "forgive": "forgave", "mistake": "mistook",
}
ING_IRR = {"be": "being", "see": "seeing", "lie": "lying", "die": "dying", "tie": "tying",
           "free": "freeing", "agree": "agreeing"}
CMP_IRR = {"good": ("better", "best"), "bad": ("worse", "worst"), "well": ("better", "best"),
           "many": ("more", "most"), "much": ("more", "most"), "little": ("less", "least"),
           "far": ("farther", "farthest"), "old": ("older", "oldest")}
# 单音节 CVC 双写（规则能覆盖大部分，个别列出来兜底）
DOUBLE = {"run", "sit", "get", "put", "stop", "shop", "swim", "begin", "cut", "hit", "let",
          "set", "plan", "drop", "skip", "trip", "nod", "hug", "dig", "win", "big", "hot",
          "wet", "sad", "fat", "thin", "red", "glad", "sunny",
          "forget", "prefer", "regret", "admit", "occur", "refer", "permit", "control"}


def syll_of(w, raw_syllable=None):
    """音节目录里有连字符才信；否则按元音组估算。"""
    if raw_syllable and "-" in raw_syllable:
        return raw_syllable.count("-") + 1
    return syll_count(w)

NO_FORM_POS = {"pron.", "prep.", "det.", "conj.", "int.", "art.", "abbr.", "num."}
# 数字词：词表里 pos 常被标成 n.，但数字不做变位（nine 曾出过 nines）
NUMERALS = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
            "eighteen", "nineteen", "twenty", "thirty", "forty", "fifty", "hundred"}
# 不可数名词：不出复数
UNCOUNTABLE = {"water", "milk", "juice", "tea", "coffee", "bread", "rice", "meat", "food",
               "homework", "music", "english", "chinese", "maths", "math", "cheese", "soup",
               "paper", "money", "hair", "news", "fruit", "chicken", "beef", "pork", "sugar",
               "salt", "ice", "snow", "fun", "weather", "art", "health", "biology",
               "geography", "physics", "chemistry", "hometown_s", "pe", "china",
               # 运动 / 学科类，一律不可数（tennis 曾出过 tennises）
               "tennis", "football", "basketball", "volleyball", "baseball", "ping-pong",
               "gymnastics", "athletics", "chess", "fun"}
# 不可比较 / 本身已是比较级：不出比较级
NON_GRADABLE = {"best", "better", "worst", "worse", "favourite", "own", "right", "wrong",
                "born", "left", "middle", "past", "next", "last", "each", "other", "same",
                "double", "single", "ok", "online", "public", "national", "international",
                "british", "chinese", "english", "italian", "august", "northern", "southern",
                "super", "more", "most", "both", "after-school", "well-kept",
                "wooden", "golden", "daily", "alive",
                # 名词性更强 / 不做比较级（twin 曾出过 twinner）
                "twin", "fun", "patient", "model", "helper", "partner", "member"}
# 本身就是复数 / 成对出现，不再变位
PLURAL_ONLY = {"clothes", "trousers", "pants", "jeans", "shoes", "glasses", "chopsticks",
               "socks", "shorts", "scissors", "noodles", "people", "police",
               "ms", "mr", "mrs"}


def is_cvc(w):
    if len(w) < 3: return False
    a, b, c = w[-3], w[-2], w[-1]
    return a not in VOWELS and b in VOWELS and c not in VOWELS and c not in "wxy"


MAN_EXCEPT = {"human", "german", "shaman"}
# 词表里首字母大写但其实不是专有名词的
CAP_OK = {"t-shirt", "ms", "mr", "mrs", "ok", "pe", "tv", "dvd", "cd", "pigsy"}


def plural(w):
    if w in PLURAL_IRR: return PLURAL_IRR[w]
    if w.endswith("man") and w not in MAN_EXCEPT: return w[:-3] + "men"
    if w.endswith("woman"): return w[:-5] + "women"
    if w.endswith(("s", "x", "z", "ch", "sh")): return w + "es"
    if w.endswith("y") and len(w) > 1 and w[-2] not in VOWELS: return w[:-1] + "ies"
    if w.endswith("o"): return w + "es"
    return w + "s"


def third(w):
    if w in THIRD_IRR: return THIRD_IRR[w]
    return plural(w)


def past(w):
    if w in PAST_IRR: return PAST_IRR[w]
    if w.endswith("e"): return w + "d"
    if w.endswith("y") and len(w) > 1 and w[-2] not in VOWELS: return w[:-1] + "ied"
    if w in DOUBLE or (syll_count(w) == 1 and is_cvc(w)): return w + w[-1] + "ed"
    return w + "ed"


def ing(w):
    if w in ING_IRR: return ING_IRR[w]
    if w.endswith("ie"): return w[:-2] + "ying"
    if w.endswith("e") and not w.endswith(("ee", "ye", "oe")): return w[:-1] + "ing"
    if w in DOUBLE or (syll_count(w) == 1 and is_cvc(w)): return w + w[-1] + "ing"
    return w + "ing"


def cmp_forms(w, syll):
    if w in CMP_IRR: return CMP_IRR[w]
    two = (syll or syll_count(w)) >= 2
    if not two:
        if w in DOUBLE or is_cvc(w): return w + w[-1] + "er", w + w[-1] + "est"
        if w.endswith("y") and w[-2] not in VOWELS: return w[:-1] + "ier", w[:-1] + "iest"
        if w.endswith("e"): return w + "r", w + "st"
        return w + "er", w + "est"
    if w.endswith("y") and w[-2] not in VOWELS: return w[:-1] + "ier", w[:-1] + "iest"
    if w.endswith(("le", "ow", "er")) and len(w) <= 6:
        return w + "r" if w.endswith("e") else w + "er", w + "st" if w.endswith("e") else w + "est"
    return "more " + w, "most " + w


def syll_count(w):
    n, prev = 0, False
    for ch in w:
        v = ch in VOWELS
        if v and not prev: n += 1
        prev = v
    if w.endswith("e") and n > 1: n -= 1
    return max(1, n)


def build(w, pos, syll):
    forms = []
    toks = {t.strip() for t in pos.replace("／", "/").split("/") if t.strip()}
    if toks and toks <= NO_FORM_POS:
        return forms, "词性无变位"
    n = "n." in toks
    v = "v." in toks or "aux." in toks
    a = "adj." in toks and w not in NON_GRADABLE  # 副词不做比较级（where / here 会算错）
    if n and w not in UNCOUNTABLE: forms.append("复数 " + plural(w))
    if v:
        forms += ["三单 " + third(w), "过去式 " + past(w), "现在分词 " + ing(w)]
    if a:
        c, s = cmp_forms(w, syll)
        forms += ["比较级 " + c, "最高级 " + s]
    return forms, ("" if forms else "词性无变位")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry", action="store_true")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--sample", type=int, default=12)
    args = ap.parse_args()

    files = {}
    lower_seen, keys = set(), set()
    for path in sorted(glob.glob(os.path.join(WB, "*.json"))):
        d = json.load(open(path))
        if "book" not in d: continue
        files[path] = d
        for u in d.get("units") or []:
            for w in u.get("words") or []:
                raw = w["word"].strip()
                keys.add(raw.lower())
                if raw[:1].islower(): lower_seen.add(raw.lower())

    stats = {"done": 0, "skip": 0}
    why = {}
    review = []
    samples = []
    for path, d in files.items():
        changed = False
        for u in d.get("units") or []:
            for w in u.get("words") or []:
                if w.get("form"):
                    continue
                raw = w["word"].strip()
                k = raw.lower()
                pos = (w.get("pos") or "").strip()

                def skip(reason):
                    key = reason
                    why[key] = why.get(key, 0) + 1
                    stats["skip"] += 1

                if not SINGLE.match(k):
                    skip("词组"); continue
                if raw[:1].isupper() and k not in lower_seen and k not in CAP_OK:
                    skip("专有名词"); continue
                if k in NUMERALS:
                    skip("数字词，不做变位"); continue
                if k in PLURAL_ONLY:
                    skip("本身即复数/成对词"); continue
                if k.endswith("s") and pos.startswith("n.") and (k[:-1] in keys or k[:-2] in keys):
                    skip("词表已收单数，这条是复数形式"); continue

                forms, reason = build(k, pos, syll_of(k, w.get("syllable")))
                if not forms:
                    skip(reason or "无变位"); continue
                w["form"] = "\n".join(forms)
                changed = True
                stats["done"] += 1
                samples.append((k, pos, w["form"]))
                if "/" in pos:
                    review.append((k, pos, "多词性，已取并集，建议人工确认"))
        if changed and args.write:
            json.dump(d, open(path, "w"), ensure_ascii=False, indent=2)
            print("写入", os.path.basename(path))

    print(f"\n单词 {len(keys)}：生成 form {stats['done']} 条，跳过 {stats['skip']} 条")
    for r, c in sorted(why.items(), key=lambda x: -x[1]):
        print(f"  {r}: {c}")
    import random; random.seed(7)
    print("\n抽样：")
    for k, pos, f in random.sample(samples, min(args.sample, len(samples))):
        print(" ", k, f"({pos})", "|", f.replace("\n", " / "))
    if review:
        print(f"\n多词性待人工 {len(review)} 条：", ", ".join(f"{r[0]}[{r[1]}]" for r in review))


if __name__ == "__main__":
    main()
