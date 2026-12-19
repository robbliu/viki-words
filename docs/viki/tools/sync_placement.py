#!/usr/bin/env python3
"""把词库 wordbank/*.json 的单元与课次级回灌到 App 内置资产 viki_library.json。

词库口径：
- 单元：wordbank 每个 `units[].unit` 就是该组词的原始单元号（负数 = 补录未分单元）。
- 课次：每个词可选 `"lesson": N`（正整数，单元内从 1 编号；0 / 缺省 = 未分课）。
  只要一本书里有一个词写了 lesson > 0，就给这本册写出与 entries 等长的 `lessons` 数组；
  没有任何 lesson 的书不写 `lessons` 键（App 视为「没有课次级」）。

只同步「书内词集能和资产 entries 全量对上」的册；对不上就跳过并打印差集，不猜归属。
`--dry-run` 只报告不落盘。

用法：
    py -3 docs/viki/tools/sync_placement.py --dry-run
    py -3 docs/viki/tools/sync_placement.py
"""
from __future__ import annotations

import argparse
import glob
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
DEFAULT_LIB = os.path.join(ROOT, "AnkiDroid", "src", "main", "res", "raw", "viki_library.json")
DEFAULT_WB = os.path.join(ROOT, "docs", "viki", "wordbank")


def load_wordbank_books(wb_dir: str) -> dict[str, dict[str, tuple[int, int]]]:
    """code -> {word_lower: (unit, lesson)}"""
    out: dict[str, dict[str, tuple[int, int]]] = {}
    for path in sorted(glob.glob(os.path.join(wb_dir, "*.json"))):
        name = os.path.basename(path)
        if name == "registry.json" or name.startswith("_"):
            continue
        try:
            data = json.load(open(path, encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            print(f"[skip] {name}: 读不了 ({exc})")
            continue
        code = (data.get("book") or {}).get("code")
        units = data.get("units") or []
        if not code or not units:
            continue
        mapping: dict[str, tuple[int, int]] = {}
        for group in units:
            try:
                unit = int(group.get("unit"))
            except (TypeError, ValueError):
                continue
            for word in group.get("words") or []:
                key = (word.get("word") or "").strip().lower()
                if not key or key in mapping:
                    continue
                try:
                    lesson = int(word.get("lesson") or 0)
                except (TypeError, ValueError):
                    lesson = 0
                if lesson < 0:
                    lesson = 0
                mapping[key] = (unit, lesson)
        if mapping:
            out[code] = mapping
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--library", default=DEFAULT_LIB)
    ap.add_argument("--wordbank", default=DEFAULT_WB)
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    lib_path = os.path.abspath(args.library)
    lib = json.load(open(lib_path, encoding="utf-8"))
    entries = lib.get("entries") or []
    wb_books = load_wordbank_books(os.path.abspath(args.wordbank))

    changed_units = 0
    changed_lessons = 0
    lesson_words = 0
    skipped = []
    for book in lib.get("books") or []:
        code = book.get("code")
        mapping = wb_books.get(code)
        if not mapping:
            continue
        idxs = book.get("entries") or []
        words = [((entries[i].get("w") or "").strip().lower() if i < len(entries) else "") for i in idxs]
        missing = sorted({w for w in words if w and w not in mapping})
        if not words or not all(words) or missing:
            skipped.append((code, f"词集对不上：资产 {len(words)} 词，词库缺 {len(missing)} 个 {missing[:5]}"))
            continue

        units = [mapping[w][0] for w in words]
        lessons = [mapping[w][1] for w in words]
        # 单单元的书（全册 / 全 0 / 全 1）不主动补 units：旧资产没有就保持没有，
        # 免得把「全册」硬显示成「第 1 单元」。多单元的书才写。
        distinct_units = {u for u in units if u >= 0}
        if len(distinct_units) > 1 or book.get("units"):
            if book.get("units") != units:
                book["units"] = units
                changed_units += 1
                print(f"[units] {code}: 写入 {len(units)} 个单元号（{sorted(set(units))}）")

        if any(v > 0 for v in lessons):
            lesson_words += sum(1 for v in lessons if v > 0)
            if book.get("lessons") != lessons:
                book["lessons"] = lessons
                changed_lessons += 1
                print(f"[lessons] {code}: 写入 {len(lessons)} 个课次号（{sum(1 for v in lessons if v > 0)} 词有课次）")
        elif "lessons" in book:
            book.pop("lessons", None)
            changed_lessons += 1
            print(f"[lessons] {code}: 词库已无课次，移除 lessons 键")

    print(
        f"[{'dry-run' if args.dry_run else 'write'}] 单元改写 {changed_units} 册 ｜ "
        f"课次改写 {changed_lessons} 册 ｜ 有课次词 {lesson_words} 个 ｜ 跳过 {len(skipped)} 册"
    )
    for code, reason in skipped:
        print(f"  - {code}: {reason}")

    if not args.dry_run and (changed_units or changed_lessons):
        with open(lib_path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(lib, f, ensure_ascii=False, separators=(",", ":"))
        print(f"写出 {lib_path} ({os.path.getsize(lib_path)/1024:.1f} KB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())