#!/usr/bin/env python3
"""按 `l2_data_fixes.json` 改词库数据（L2 词典覆盖闸门的人工处置表）。

为什么要单独一份表：闸门的「bad_morphology / 假形近词」按 SOP 第 8 步必须**改数据**，
不能靠往 lexicon-extra 里塞词蒙混过关。表里每一条都是可评审的具体修改，脚本只执行、不判断。

用法：
  python3 apply_data_fixes.py --wordbank <docs/viki/wordbank> --fixes l2_data_fixes.json [--dry-run]
"""
from __future__ import annotations

import argparse
import glob
import json
import os


def clean_field(text: str, drop_tokens: set[str], fix: dict[str, str], dropped: list, word: str, field: str) -> str:
    kept = []
    for line in (text or "").split("\n"):
        if not line.strip():
            continue
        head = line.split("::")[0].strip()
        if head.lower() in drop_tokens:
            dropped.append((word, field, head))
            continue
        if head in fix:
            dropped.append((word, field, f"{head} -> {fix[head]}"))
            line = fix[head] + line[len(head):]
        kept.append(line)
    return "\n".join(kept)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", required=True)
    ap.add_argument("--fixes", required=True)
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()

    fx = json.load(open(a.fixes, encoding="utf-8"))
    form_drop = {t.lower() for t in fx.get("form_drop_tokens", [])}
    form_fix = fx.get("form_fix", {})
    conf_drop = {t.lower() for t in fx.get("confusable_drop", [])}
    coll_drop = {t.lower() for t in fx.get("collocation_drop", [])}
    conf_text_fix = fx.get("confusable_text_fix", {})

    changes = []
    touched = 0
    for path in sorted(glob.glob(os.path.join(a.wordbank, "*.json"))):
        name = os.path.basename(path)
        if name.startswith("_"):
            continue
        data = json.load(open(path, encoding="utf-8"))
        if "units" not in data:
            continue
        book_changed = False
        for unit in data["units"]:
            for w in unit.get("words") or []:
                word = w.get("word", "")
                if w.get("form"):
                    before = w["form"]
                    out = clean_field(before, form_drop, form_fix, changes, word, "form")
                    if out != before:
                        book_changed = True
                        if out:
                            w["form"] = out
                        else:
                            w.pop("form", None)
                if w.get("confusable"):
                    before = w["confusable"]
                    out = clean_field(before, conf_drop, {}, changes, word, "confusable")
                    for src, dst in conf_text_fix.items():
                        out = out.replace(src + "::", dst + "::")
                    if out != before:
                        book_changed = True
                        if out:
                            w["confusable"] = out
                        else:
                            w.pop("confusable", None)
                if w.get("collocation"):
                    before = w["collocation"]
                    out = clean_field(before, coll_drop, {}, changes, word, "collocation")
                    if out != before:
                        book_changed = True
                        if out:
                            w["collocation"] = out
                        else:
                            w.pop("collocation", None)
        if book_changed:
            touched += 1
            if not a.dry_run:
                open(path, "w", encoding="utf-8").write(json.dumps(data, ensure_ascii=False, indent=1))

    for c in changes:
        print("\t".join(c))
    print(f"[apply_fixes] 改动 {len(changes)} 处，涉及 {touched} 册"
          + ("（dry-run 未写盘）" if a.dry_run else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
