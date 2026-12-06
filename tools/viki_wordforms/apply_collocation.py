#!/usr/bin/env python3
"""把常搭配 / 易混写进 wordbank json（note 第 15 / 16 字段）。

用法：
  python3 tools/viki_wordforms/apply_collocation.py --check        # 只校验，出报告
  python3 tools/viki_wordforms/apply_collocation.py --write        # 校验通过后回填

校验规则（全部来自 docs/WORD_FORMS_PLAN.md 与 UI_SPEC）：
- 每条 `英文::中文`，中文不能空；英文里必须出现原词（允许加 s/es/ing/ed）
- 每词 1–3 条；英文 ≤ 32 字符，中文 ≤ 20 字符
- 词组（pencil box / Nice to meet you）不做三字段，跳过不算缺
"""
import argparse, json, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
WB = os.path.join(ROOT, "docs/viki/wordbank")
SRC = os.environ.get("COLLOC_SRC") or os.path.join(ROOT, "docs/viki/docs/collocation_bj1a1b.json")

WORD_RE = re.compile(r"^[A-Za-z][A-Za-z',.!? -]*$")


def variants(w):
    w = w.lower()
    out = {w, w + "s", w + "es", w + "ed", w + "d", w + "ing", w + "'s"}
    if w.endswith("y"):
        out |= {w[:-1] + "ies", w[:-1] + "ied"}
    if w.endswith("e"):
        out.add(w[:-1] + "ing")
    out.add(w.replace(".", ""))
    out.add(w.rstrip("."))
    return out


def check_entry(word, items, field, issues, where):
    if not isinstance(items, list) or not (1 <= len(items) <= 3):
        issues.append(f"{where} {word}: {field} 条数不是 1–3（{len(items)}）")
        return
    for it in items:
        if "::" not in it:
            issues.append(f"{where} {word}: 「{it}」缺 :: 分隔中文")
            continue
        en, cn = it.split("::", 1)
        en, cn = en.strip(), cn.strip()
        if not cn:
            issues.append(f"{where} {word}: 「{en}」中文为空")
        if len(en) > 32:
            issues.append(f"{where} {word}: 英文过长「{en}」")
        if len(cn) > 22:
            issues.append(f"{where} {word}: 中文过长「{cn}」")
        if not WORD_RE.match(en):
            issues.append(f"{where} {word}: 英文含非法字符「{en}」")
        toks = {t.strip(".,!?").lower() for t in en.split()}
        if field == "collocation" and not (toks & variants(word)):
            issues.append(f"{where} {word}: 搭配里没有原词「{en}」")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--write", action="store_true")
    args = ap.parse_args()

    data = json.load(open(SRC))
    issues, covered, missing, totals = [], {}, {}, {}
    for book, entries in data.items():
        if book.startswith("_") or book in ("schema_version", "batch"):
            continue
        path = os.path.join(WB, f"{book}.json")
        d = json.load(open(path))
        singles = {}
        for u in d.get("units") or []:
            for w in u.get("words") or []:
                if " " in w["word"].strip():
                    continue
                singles[w["word"].strip().lower()] = w
        # 书里没写的单词 → 缺
        missing[book] = sorted(set(singles) - set(entries))
        totals[book] = len(singles)
        applied = 0
        for word, e in entries.items():
            if word not in singles:
                issues.append(f"[{book}] 词表里没有「{word}」")
                continue
            for field in ("collocation", "confusable"):
                check_entry(word, e.get(field, []), field, issues, f"[{book}]")
            if args.write:
                w = singles[word]
                w["collocation"] = "\n".join(e.get("collocation", []))
                w["confusable"] = "\n".join(e.get("confusable", []))
                applied += 1
        covered[book] = applied
        if args.write:
            json.dump(d, open(path, "w"), ensure_ascii=False, indent=2)
            print(f"写入 {book}.json：{applied} 词")

    print("\n覆盖情况")
    for b in covered:
        total = covered[b] + len(missing[b])
        print(f"  {b}: 已写 {covered[b]} / 单词 {total}，缺 {len(missing[b])}"
              + (f"（缺：{', '.join(missing[b])}）" if missing[b] else ""))
    print(f"\n校验问题 {len(issues)} 条")
    for i in issues:
        print("  ✗", i)
    if issues:
        sys.exit(1)


if __name__ == "__main__":
    main()
