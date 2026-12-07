#!/usr/bin/env python3
"""词形字段规范化：「标签 值」→「值::标签」

背景：2026-12 之前的 form 写成「复数 schools」「三单 goes」这种中文在前的格式。
界面 parseVikiPhrases 遇到没有 :: 的行会把整行当英文、中文留空，
于是 chip 上直接显示「复数 schools」，点小喇叭还会拿这串中文去当英文朗读。

统一改成「schools::复数」后：英文可点进词库、可朗读，中文标签单独显示。

用法：
  py -3 normalize_forms.py --dry-run    # 只看统计
  py -3 normalize_forms.py              # 就地改写 wordbank/*.json
"""
from __future__ import annotations

import argparse
import json
import re
from pathlib import Path

LABELS = ("复数", "三单", "过去式", "过去分词", "现在分词", "比较级", "最高级")
# 「复数 schools」→ groups: 标签 + 值
LINE_RE = re.compile(rf"^({'|'.join(LABELS)})\s+(.+)$")


def convert(form: str) -> tuple[str, int]:
    """返回（转换后的文本，改动行数）。已含 :: 的行原样保留，保证幂等。"""
    out: list[str] = []
    changed = 0
    for raw in form.split("\n"):
        line = raw.strip()
        if not line:
            out.append(raw)
            continue
        if "::" in line:
            out.append(line)
            continue
        m = LINE_RE.match(line)
        if not m:
            out.append(line)
            continue
        label, value = m.group(1), m.group(2).strip()
        out.append(f"{value}::{label}")
        changed += 1
    return "\n".join(out), changed


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", default=str(Path(__file__).resolve().parent.parent / "wordbank"))
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    wb = Path(args.wordbank)
    files = 0
    lines = 0
    words = 0
    for path in sorted(wb.glob("*.json")):
        if path.name == "registry.json" or path.name.startswith("_"):
            continue
        data = json.loads(path.read_text(encoding="utf-8"))
        hit = 0
        for unit in data["units"]:
            for w in unit["words"]:
                f = w.get("form")
                if not f:
                    continue
                new, changed = convert(f)
                if changed:
                    w["form"] = new
                    hit += changed
                    words += 1
        if hit:
            files += 1
            lines += hit
            if not args.dry_run:
                path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{'[dry-run] ' if args.dry_run else ''}改写 {lines} 行 / {words} 个词 / {files} 个词包")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
