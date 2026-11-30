#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成词形变化表 word_forms.json（供题型 T9「词形变化」使用）。

口径：
- 只收小学阶段会考、且在教材里出现过的词形（复数 / 三单 / 过去式 / -ing / 比较级 / 最高级）。
- 正确答案人工整理；干扰项按规则自动生成（拼错式、过度规则化式）+ 少量人工指定，
  保证干扰项都是"孩子容易写错的样子"，而不是随手乱造。
- 每条一个答案，便于判对；同一词的不同形态拆成多条。
"""

import json
import os

# (词, 类型, 提问, 答案[, 额外干扰项])
NOUNS = [
    ("child", "复数", "children", ["childs", "childrens"]),
    ("man", "复数", "men", ["mans", "mens"]),
    ("woman", "复数", "women", ["womans", "womens"]),
    ("foot", "复数", "feet", ["foots", "feets"]),
    ("tooth", "复数", "teeth", ["tooths", "teeths"]),
    ("mouse", "复数", "mice", ["mouses", "mices"]),
    ("sheep", "复数", "sheep", ["sheeps", "sheepes", "sheepies"]),
    ("deer", "复数", "deer", ["deers", "deeres", "deeries"]),
    ("fish", "复数", "fish", ["fishes", "fishs", "fishies"]),
    ("person", "复数", "people", ["persons", "peoples"]),
    ("leaf", "复数", "leaves", ["leafs", "leafes"]),
    ("knife", "复数", "knives", ["knifes", "knifes"]),
    ("wife", "复数", "wives", ["wifes", "wifees"]),
    ("half", "复数", "halves", ["halfs", "halve"]),
    ("shelf", "复数", "shelves", ["shelfs", "shelve"]),
    ("potato", "复数", "potatoes", ["potatos", "potatoe"]),
    ("tomato", "复数", "tomatoes", ["tomatos", "tomatoe"]),
    ("photo", "复数", "photos", ["photoes", "photots", "photo"]),
    ("piano", "复数", "pianos", ["pianoes", "pianoies"]),
    ("box", "复数", "boxes", ["boxs", "boxies"]),
    ("bus", "复数", "buses", ["buss", "busses"]),
    ("glass", "复数", "glasses", ["glasss", "glassies"]),
    ("watch", "复数", "watches", ["watchs", "watchies"]),
    ("brush", "复数", "brushes", ["brushs", "brushies"]),
    ("baby", "复数", "babies", ["babys", "babyes"]),
    ("city", "复数", "cities", ["citys", "cityes"]),
    ("story", "复数", "stories", ["storys", "storyes"]),
    ("family", "复数", "families", ["familys", "familyes"]),
    ("party", "复数", "parties", ["partys", "partyies"]),
    ("day", "复数", "days", ["daies", "dayes"]),
    ("boy", "复数", "boys", ["boies", "boyes"]),
    ("key", "复数", "keys", ["keies", "keyes"]),
    ("toy", "复数", "toys", ["toies", "toyes"]),
]

THIRD = [
    ("have", "第三人称单数", "has", ["haves", "havs"]),
    ("do", "第三人称单数", "does", ["dos", "doies"]),
    ("go", "第三人称单数", "goes", ["gos", "goies"]),
    ("watch", "第三人称单数", "watches", ["watchs", "watchies"]),
    ("study", "第三人称单数", "studies", ["studys", "studyies"]),
    ("fly", "第三人称单数", "flies", ["flys", "flyes"]),
    ("carry", "第三人称单数", "carries", ["carrys", "carryies"]),
    ("play", "第三人称单数", "plays", ["plaies", "playes"]),
    ("say", "第三人称单数", "says", ["saies", "sayes"]),
    ("wash", "第三人称单数", "washes", ["washs", "washies"]),
    ("teach", "第三人称单数", "teaches", ["teachs", "teachies"]),
    ("fix", "第三人称单数", "fixes", ["fixs", "fixies"]),
    ("miss", "第三人称单数", "misses", ["misss", "missies"]),
    ("hurry", "第三人称单数", "hurries", ["hurryes", "hurryies"]),
]

PAST = [
    ("be", "过去式", "was", ["is", "been"]),
    ("go", "过去式", "went", ["goed", "gone"]),
    ("do", "过去式", "did", ["doed", "done"]),
    ("have", "过去式", "had", ["haved", "haves"]),
    ("eat", "过去式", "ate", ["eated", "eaten"]),
    ("drink", "过去式", "drank", ["drinked", "drunk"]),
    ("see", "过去式", "saw", ["seed", "seen"]),
    ("take", "过去式", "took", ["taked", "taken"]),
    ("come", "过去式", "came", ["comed", "comen"]),
    ("get", "过去式", "got", ["getted", "gotten"]),
    ("give", "过去式", "gave", ["gived", "given"]),
    ("make", "过去式", "made", ["maked", "maked"]),
    ("say", "过去式", "said", ["sayed", "sayd"]),
    ("run", "过去式", "ran", ["runned", "runs"]),
    ("swim", "过去式", "swam", ["swimed", "swum"]),
    ("sing", "过去式", "sang", ["singed", "sung"]),
    ("read", "过去式", "read", ["readed", "readen", "reade"]),
    ("write", "过去式", "wrote", ["writed", "written"]),
    ("draw", "过去式", "drew", ["drawed", "drawn"]),
    ("know", "过去式", "knew", ["knowed", "known"]),
    ("think", "过去式", "thought", ["thinked", "thinken"]),
    ("buy", "过去式", "bought", ["buyed", "boughed"]),
    ("bring", "过去式", "brought", ["bringed", "brang"]),
    ("teach", "过去式", "taught", ["teached", "teached"]),
    ("catch", "过去式", "caught", ["catched", "catchd"]),
    ("find", "过去式", "found", ["finded", "fanded"]),
    ("tell", "过去式", "told", ["telled", "toled"]),
    ("speak", "过去式", "spoke", ["speaked", "spoken"]),
    ("sleep", "过去式", "slept", ["sleeped", "sleept"]),
    ("put", "过去式", "put", ["putted", "puts", "puting"]),
    ("cut", "过去式", "cut", ["cutted", "cuts", "cutting"]),
    ("let", "过去式", "let", ["letted", "lets", "letting"]),
    ("sit", "过去式", "sat", ["sitted", "sits"]),
    ("stand", "过去式", "stood", ["standed", "standen"]),
    ("fly", "过去式", "flew", ["flied", "flown"]),
    ("ride", "过去式", "rode", ["rided", "ridden"]),
    ("drive", "过去式", "drove", ["drived", "driven"]),
    ("wear", "过去式", "wore", ["weared", "worn"]),
    ("win", "过去式", "won", ["winned", "wons"]),
    ("lose", "过去式", "lost", ["losed", "loosed"]),
    ("meet", "过去式", "met", ["meeted", "meeten"]),
    ("fall", "过去式", "fell", ["falled", "fallen"]),
    ("feel", "过去式", "felt", ["feeled", "feeled"]),
    ("leave", "过去式", "left", ["leaved", "leaft"]),
    ("begin", "过去式", "began", ["begined", "begun"]),
    ("break", "过去式", "broke", ["breaked", "broken"]),
    ("choose", "过去式", "chose", ["choosed", "chosen"]),
    ("forget", "过去式", "forgot", ["forgeted", "forgotten"]),
    ("hurt", "过去式", "hurt", ["hurted", "hurts", "hurting"]),
    ("keep", "过去式", "kept", ["keeped", "keepen"]),
    ("send", "过去式", "sent", ["sended", "sented"]),
    ("spend", "过去式", "spent", ["spended", "spented"]),
    ("throw", "过去式", "threw", ["throwed", "thrown"]),
    ("wake", "过去式", "woke", ["waked", "woken"]),
    ("build", "过去式", "built", ["builded", "buildt"]),
    ("hold", "过去式", "held", ["holded", "holden"]),
    ("hear", "过去式", "heard", ["heared", "hearen"]),
    ("pay", "过去式", "paid", ["payed", "payd"]),
    ("sell", "过去式", "sold", ["selled", "solden"]),
]

ING = [
    ("run", "-ing 形式", "running", ["runing", "runnning", "runin"]),
    ("swim", "-ing 形式", "swimming", ["swiming", "swimmimg"]),
    ("sit", "-ing 形式", "sitting", ["siting", "sittingg"]),
    ("get", "-ing 形式", "getting", ["geting", "gettingg"]),
    ("put", "-ing 形式", "putting", ["puting", "puttingg"]),
    ("begin", "-ing 形式", "beginning", ["begining", "beginnning", "beginin"]),
    ("stop", "-ing 形式", "stopping", ["stoping", "stoppingg"]),
    ("shop", "-ing 形式", "shopping", ["shoping", "shoppping", "shopng"]),
    ("write", "-ing 形式", "writing", ["writeing", "writting"]),
    ("make", "-ing 形式", "making", ["makeing", "makking"]),
    ("take", "-ing 形式", "taking", ["takeing", "takking"]),
    ("come", "-ing 形式", "coming", ["comeing", "comming"]),
    ("dance", "-ing 形式", "dancing", ["danceing", "dansing"]),
    ("have", "-ing 形式", "having", ["haveing", "havving"]),
    ("see", "-ing 形式", "seeing", ["seing", "seeeing", "seein"]),
    ("play", "-ing 形式", "playing", ["plaing", "playying"]),
    ("read", "-ing 形式", "reading", ["readding", "readng"]),
    ("open", "-ing 形式", "opening", ["openning", "openng"]),
    ("eat", "-ing 形式", "eating", ["eatting", "eatng"]),
]

COMP = [
    ("big", "比较级", "bigger", ["biger", "more big"]),
    ("hot", "比较级", "hotter", ["hoter", "more hot"]),
    ("thin", "比较级", "thinner", ["thiner", "more thin"]),
    ("fat", "比较级", "fatter", ["fater", "more fat"]),
    ("sad", "比较级", "sadder", ["sader", "more sad"]),
    ("happy", "比较级", "happier", ["happyer", "more happy"]),
    ("easy", "比较级", "easier", ["easyer", "more easy"]),
    ("heavy", "比较级", "heavier", ["heavyer", "more heavy"]),
    ("busy", "比较级", "busier", ["busyer", "more busy"]),
    ("early", "比较级", "earlier", ["earlyer", "more early"]),
    ("good", "比较级", "better", ["gooder", "more good"]),
    ("bad", "比较级", "worse", ["bader", "more bad"]),
    ("many", "比较级", "more", ["manyer", "most"]),
    ("far", "比较级", "farther", ["farer", "more far"]),
    ("little", "比较级", "less", ["littler", "more little"]),
    ("old", "比较级", "older", ["more old", "oldder"]),
    ("tall", "比较级", "taller", ["more tall", "tallest", "tall"]),
    ("small", "比较级", "smaller", ["more small", "smallerer"]),
    ("long", "比较级", "longer", ["more long", "longger"]),
    ("short", "比较级", "shorter", ["more short", "shortter"]),
    ("fast", "比较级", "faster", ["more fast", "fastter"]),
    ("slow", "比较级", "slower", ["more slow", "slowwer"]),
    ("young", "比较级", "younger", ["more young", "youngger"]),
    ("cold", "比较级", "colder", ["more cold", "coldder"]),
    ("warm", "比较级", "warmer", ["more warm", "warmmer"]),
    ("nice", "比较级", "nicer", ["more nice", "niccer"]),
    ("large", "比较级", "larger", ["more large", "largger"]),
]

SUP = [
    ("big", "最高级", "biggest", ["bigest", "most big"]),
    ("hot", "最高级", "hottest", ["hotest", "most hot"]),
    ("happy", "最高级", "happiest", ["happyest", "most happy"]),
    ("easy", "最高级", "easiest", ["easyest", "most easy"]),
    ("good", "最高级", "best", ["goodest", "most good"]),
    ("bad", "最高级", "worst", ["badest", "most bad"]),
    ("many", "最高级", "most", ["manyest", "more"]),
    ("tall", "最高级", "tallest", ["most tall", "taller", "tall"]),
    ("long", "最高级", "longest", ["most long", "longer", "long"]),
    ("young", "最高级", "youngest", ["most young", "younger", "young"]),
    ("nice", "最高级", "nicest", ["most nice", "nicer", "nice"]),
    ("large", "最高级", "largest", ["most large", "larger", "large"]),
]

def _plural_fallback(w):
    """兜底干扰项：按"孩子最常犯的错"排序——直接加 s、加 es、把 y 变 ies、干脆不变。"""
    extra = [w + "s", w + "es", w]
    if w.endswith("y") and len(w) > 1:
        extra.insert(2, w[:-1] + "ies")
    return extra


def _third_fallback(w):
    extra = [w + "s", w + "es", w]
    if w.endswith("y"):
        extra.insert(2, w[:-1] + "ies")
    return extra


def _past_fallback(w):
    return [w + "ed", w + "d", w]


def _ing_fallback(w):
    extra = [w + "ing", w]
    if w.endswith("e"):
        extra.insert(1, w[:-1] + "ing")
    return extra


def _er_fallback(w):
    extra = [w + "er", "more " + w, w]
    if w.endswith("y"):
        extra.insert(1, w[:-1] + "ier")
    return extra


def _est_fallback(w):
    extra = [w + "est", "most " + w, w]
    if w.endswith("y"):
        extra.insert(1, w[:-1] + "iest")
    return extra


KIND_SUFFIX = {
    "plural": "s",
    "third": "s",
    "past": "ed",
    "ing": "ing",
    "comparative": "er",
    "superlative": "est",
}

KIND_FALLBACK = {
    "plural": _plural_fallback,
    "third": _third_fallback,
    "past": _past_fallback,
    "ing": _ing_fallback,
    "comparative": _er_fallback,
    "superlative": _est_fallback,
}

GROUPS = [
    ("plural", "名词复数", NOUNS),
    ("third", "第三人称单数", THIRD),
    ("past", "动词过去式", PAST),
    ("ing", "-ing 形式", ING),
    ("comparative", "比较级", COMP),
    ("superlative", "最高级", SUP),
]


def fill_distractors(answer, extra, fallback, word="", suffix=""):
    out = []
    for d in extra + fallback:
        d = d.strip()
        if not d or d == answer or d in out:
            continue
        out.append(d)
        if len(out) == 3:
            break
    # 仍然不够 3 条时，用"双写尾字母/砍掉尾字母"的拼错式补齐
    if len(out) < 3 and word and suffix:
        for d in (word[:-1] + word[-1] * 2 + suffix, word[:-1] + suffix):
            d = d.strip()
            if not d or d == answer or d in out:
                continue
            out.append(d)
            if len(out) == 3:
                break
    return out


def main() -> None:
    entries = []
    for kind, label, rows in GROUPS:
        for word, question, answer, extra in rows:
            fallback = KIND_FALLBACK[kind](word)
            dist = fill_distractors(answer, extra, fallback, word, KIND_SUFFIX[kind])
            if len(dist) < 3:
                raise SystemExit(f"not enough distractors: {word} {answer} -> {dist}")
            entries.append(
                {
                    "word": word,
                    "kind": kind,
                    "kind_label": label,
                    "prompt": f"{word} 的{question}是？",
                    "answer": answer,
                    "distractors": dist,
                }
            )

    data = {
        "schema_version": "1.0",
        "kind": "word_forms",
        "generated": "2026-11-29",
        "note": "小学高频词形变化，答案为人工整理，干扰项为规则拼错式/过度规则化式",
        "count": len(entries),
        "kinds": [g[0] for g in GROUPS],
        "entries": entries,
    }

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(root, "anki-fork/AnkiDroid/src/main/assets/word_forms.json")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"written {out}  count={len(entries)}")


if __name__ == "__main__":
    main()
