#!/usr/bin/env python3
"""清理 `form` 字段里由上游批量规则生成的假词形（数据修正，不补词典）。

背景：百词斩 zpack 里的 `variant` 是**按词随机挂整套词形**的——`large` 挂着
larging/larged、`basket` 挂着 basketing/basketed、`while`（连词）挂着 whiles/whiled、
`information` 挂着 informations。闸门 L2 会把它们判成 oov/bad_morphology，
SOP 第 8 步的处置是「改数据，不补词典」。

做法：**只删不加**。按词条自身的 `pos` 决定允许哪些标签，再验形态是否真的由该词派生：

  n.                  → 复数（不可数名词不生成）
  v. / vt. / vi.      → 第三人称单数 / 过去式 / 过去分词 / 现在分词
  adj. / adv.         → 比较级 / 最高级，且该词形必须真实存在于词典
                        （purpler / elderer / worther 词典里没有 → 删，保留 more purple 的说法）

用法：
  python3 fix_generated_forms.py --wordbank <docs/viki/wordbank> --lexicon <kokoro目录> [--dry-run]
"""
from __future__ import annotations

import argparse
import glob
import json
import os
import re

NOUN = {"n."}
VERB = {"v.", "vt.", "vi."}
ADJ = {"adj.", "adv."}

LABEL_POS = {
    "复数": NOUN,
    "第三人称单数": VERB,
    "过去式": VERB,
    "过去分词": VERB,
    "现在分词": VERB,
    "比较级": ADJ,
    "最高级": ADJ,
}

LABEL_ALIAS = {"三单": "第三人称单数"}

IRREGULAR_CMP = {
    ("good", "比较级"): "better", ("good", "最高级"): "best",
    ("well", "比较级"): "better", ("well", "最高级"): "best",
    ("bad", "比较级"): "worse", ("bad", "最高级"): "worst",
    ("badly", "比较级"): "worse", ("badly", "最高级"): "worst",
    ("many", "比较级"): "more", ("many", "最高级"): "most",
    ("much", "比较级"): "more", ("much", "最高级"): "most",
    ("little", "比较级"): "less", ("little", "最高级"): "least",
    ("far", "比较级"): "farther", ("far", "最高级"): "farthest",
    ("old", "比较级"): "older", ("old", "最高级"): "oldest",
    ("ill", "比较级"): "worse", ("ill", "最高级"): "worst",
}

UNCOUNTABLE = {
    "information", "equipment", "homework", "housework", "music", "advice", "news",
    "furniture", "weather", "money", "bread", "water", "rice", "knowledge", "luggage",
    "baggage", "progress", "traffic", "milk", "cheese", "salt", "sugar", "fun",
    "health", "luck", "rubbish", "homework", "paper", "police", "staff", "physics",
    "maths", "mathematics", "english", "chinese", "homework",
}

VOWELS = "aeiou"

# 情态动词没有第三人称单数/过去式/分词，百词斩却照样给 should 挂了 shoulds/shoulded
MODALS = {"can", "could", "may", "might", "must", "shall", "should", "will", "would", "ought"}


def load_dict(path: str) -> set[str]:
    out = set()
    for name in ("lexicon-us-en.txt", "lexicon-gb-en.txt", "lexicon-extra.txt"):
        p = os.path.join(path, name)
        if not os.path.exists(p):
            continue
        with open(p, encoding="utf-8", errors="ignore") as f:
            for line in f:
                w = line.split(" ")[0].strip().lower()
                if w and not w.startswith("#"):
                    out.add(w)
    return out


def syllables(word: str) -> int:
    return max(1, len(re.findall(r"[aeiouy]+", word.lower())))


def plural_ok(w: str, t: str) -> bool:
    # 多词短语（pencil box）只变最后一个词
    if " " in w:
        head, last = w.rsplit(" ", 1)
        return t.startswith(head + " ") and plural_ok(last, t[len(head) + 1:])
    cands = {w + "s", w + "es"}
    if w.endswith("y") and len(w) > 1 and w[-2] not in VOWELS:
        cands.add(w[:-1] + "ies")
    if w.endswith(("s", "x", "z", "ch", "sh")):
        cands.add(w + "es")
    if w.endswith("f"):
        cands.add(w[:-1] + "ves")
    if w.endswith("fe"):
        cands.add(w[:-2] + "ves")
    if w.endswith("o"):
        cands.add(w + "es")
    if w.endswith("man"):
        cands.add(w[:-3] + "men")
    if w.endswith("woman"):
        cands.add(w[:-5] + "women")
    return t in cands


def verb_ok(w: str, t: str, label: str) -> bool:
    # 去 e / 双写尾辅音 / y→i 三种规则变体
    stems = {w}
    if w.endswith("e"):
        stems.add(w[:-1])
    if len(w) > 2 and w[-1] not in VOWELS and w[-2] in VOWELS and w[-3] not in VOWELS:
        stems.add(w + w[-1])
    if w.endswith("y") and len(w) > 1 and w[-2] not in VOWELS:
        stems.add(w[:-1] + "i")
    if label == "现在分词":
        return any(t == s + "ing" for s in stems)
    return any(t in (s + "ed", s + "d") for s in stems)


def cmp_ok(w: str, t: str, label: str, entries: set[str]) -> bool:
    # 分析式比较级（more/most X）是合法写法，不能当成假词形
    if t in (("more " + w), ("most " + w)):
        return True
    if IRREGULAR_CMP.get((w, label)) == t:
        return True
    suf = "er" if label == "比较级" else "est"
    return t.endswith(suf) and t in entries


def fix_word(w: dict, entries: set[str]) -> list[tuple[str, str, str]]:
    """返回被删掉的 (token, label, reason)。

    判据分层，越靠后越宽松：先看词性配不配这个标签（最硬的错），
    再看形态能不能由该词派生，最后只要词典里有这个词形就放行
    （lent / dealt / hit 这类不规则变化只靠规则推不出来）。
    """
    raw = (w.get("form") or "").strip()
    if not raw:
        return []
    pos = (w.get("pos") or "").strip()
    base = (w.get("word") or "").strip().lower()
    kw = base.replace(" ", "")
    kept, dropped = [], []
    seen = set()
    for line in raw.split("\n"):
        line = line.strip()
        if "::" not in line:
            if line:
                kept.append(line)
            continue
        tok, label = [x.strip() for x in line.split("::", 1)]
        label = LABEL_ALIAS.get(label, label)
        low = tok.lower()
        if not tok:
            dropped.append((tok, label, "空词形"))
            continue
        if (low, label) in seen:
            dropped.append((tok, label, "同标签重复"))
            continue
        allowed = LABEL_POS.get(label)
        if allowed is None:
            dropped.append((tok, label, "未知标签"))
            continue
        if pos not in allowed:
            dropped.append((tok, label, f"pos {pos} 不该有{label}"))
            continue
        if kw in MODALS and label in ("第三人称单数", "过去式", "过去分词", "现在分词"):
            dropped.append((tok, label, "情态动词无此变形"))
            continue
        in_dict = low in entries
        if label == "复数" and kw in UNCOUNTABLE:
            dropped.append((tok, label, "不可数名词无复数"))
            continue
        if label in ("复数", "第三人称单数"):
            if not (in_dict or plural_ok(kw, low)):
                dropped.append((tok, label, f"{label}形态不成立"))
                continue
        elif label in ("过去式", "过去分词", "现在分词"):
            if not (in_dict or verb_ok(kw, low, label)):
                dropped.append((tok, label, f"{label}形态不成立"))
                continue
        elif label in ("比较级", "最高级"):
            if not cmp_ok(kw, low, label, entries):
                dropped.append((tok, label, "词典无此比较级（应为 more/most 形式）"))
                continue
        seen.add((low, label))
        kept.append(line)
    if kept:
        w["form"] = "\n".join(kept)
    else:
        w.pop("form", None)
    return dropped


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", required=True)
    ap.add_argument("--lexicon", required=True)
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()

    entries = load_dict(a.lexicon)
    total_drop, changed, rows = 0, 0, []
    for path in sorted(glob.glob(os.path.join(a.wordbank, "*.json"))):
        name = os.path.basename(path)
        if name.startswith("_"):
            continue
        data = json.load(open(path, encoding="utf-8"))
        if "units" not in data:
            continue
        code = (data.get("book") or {}).get("code") or name[:-5]
        hit = 0
        for unit in data["units"]:
            for w in unit.get("words") or []:
                dropped = fix_word(w, entries)
                for tok, label, why in dropped:
                    rows.append((code, w.get("word"), tok, label, why))
                    hit += 1
        if hit:
            changed += 1
            total_drop += hit
            if not a.dry_run:
                open(path, "w", encoding="utf-8").write(json.dumps(data, ensure_ascii=False, indent=1))

    for r in rows:
        print("\t".join(str(x) for x in r))
    print(f"[fix_forms] 删掉 {total_drop} 条假词形，涉及 {changed} 册 -> {a.wordbank}"
          + ("（dry-run 未写盘）" if a.dry_run else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
