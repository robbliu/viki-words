#!/usr/bin/env python3
"""词形 / 常搭配 / 易混 覆盖率体检。

用法：
  python3 tools/viki_wordforms/coverage.py --report
  python3 tools/viki_wordforms/coverage.py --report --out todo.txt

口径：
- 只统计单词（正则 [a-z'-]+），词组（Good morning）不做变位，跳过；
- 「已有数据」目前只有 assets/word_forms.json（词形变化题，130 词），
  卡片背面的 note 14-16 三个字段在词表 json 里还不存在，等生成后回填。
"""
import argparse
import glob
import json
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
WB = os.path.join(ROOT, "docs/viki/wordbank")
ASSETS = os.path.join(ROOT, "AnkiDroid/src/main/assets")
SINGLE = re.compile(r"^[a-z'-]+$")


def load_words():
    words = {}
    for path in sorted(glob.glob(os.path.join(WB, "*.json"))):
        data = json.load(open(path))
        if "book" not in data:
            continue
        for unit in data.get("units") or []:
            for w in unit.get("words") or []:
                words.setdefault(w["word"].strip().lower(), w)
    return words


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--report", action="store_true")
    ap.add_argument("--out")
    args = ap.parse_args()

    words = load_words()
    single = {k: v for k, v in words.items() if SINGLE.match(k)}
    phrases = {k: v for k, v in words.items() if not SINGLE.match(k)}

    forms = json.load(open(os.path.join(ASSETS, "word_forms.json")))["entries"]
    form_words = {e["word"].lower() for e in forms}
    covered = form_words & set(single)
    missing = sorted(set(single) - form_words)

    print(f"词表条目 {len(words)}：单词 {len(single)}，词组 {len(phrases)}")
    print(f"已有词形变化数据（word_forms.json）：{len(form_words)} 词，其中在词表内 {len(covered)}")
    print(f"单词覆盖率 {100 * len(covered) / max(1, len(single)):.1f}%；待补 {len(missing)} 个")

    # 词表 json 里已回填的 form / collocation / confusable
    for field in ("form", "collocation", "confusable"):
        n = sum(1 for w in words.values() if w.get(field))
        print(f"词表内已填 {field}: {n} / {len(words)}")
    if args.out:
        open(args.out, "w").write("\n".join(missing) + "\n")
        print(f"待补清单写入 {args.out}")


if __name__ == "__main__":
    main()
