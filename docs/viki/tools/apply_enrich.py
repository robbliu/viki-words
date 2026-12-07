#!/usr/bin/env python3
"""把人工补充表合并进 wordbank/*.json（词形 / 常搭配 / 易混 + 例句 2、3 条）

补充表格式（docs/assets/enrich_patch.json）：
{
  "BJ-1A": {
    "pencil box": {
      "form": "pencil boxes::复数",              // 给了就整体覆盖，必须每行 en::cn
      "collocation": "a new pencil box::一个新文具盒",
      "confusable": "pencil case::笔袋（软的那种）",
      "add_example_en": "My pencil box is in my bag.\nI have three pencils in it.",
      "add_example_cn": "我的文具盒在书包里。\n里面有三支铅笔。"
    }
  }
}

语义：add_example_* 是**追加**（接在现有第 1 条后面），不是覆盖；补完总数不得超过 3 条。
已有非空值默认不覆盖（防止手滑丢数据），要改必须加 --force。

用法：
  py -3 apply_enrich.py --patch docs/assets/enrich_patch.json --dry-run
  py -3 apply_enrich.py --patch docs/assets/enrich_patch.json
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FIELDS = ("form", "collocation", "confusable")
MAX_EXAMPLES = 3
# 值与界面 VikiComponents.POS_CN 严格对齐，多一个都会在卡上裸露英文
POS_OK = {
    "n.", "v.", "vt.", "vi.", "adj.", "adv.", "prep.", "conj.",
    "pron.", "num.", "art.", "int.", "aux.", "phr.",
}
# 三字段写 "-" 表示主动清空（例如月份被误填了「复数」）
CLEAR = "-"


def lines_of(s: str) -> list[str]:
    return [x for x in (s or "").split("\n") if x.strip()]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--patch", required=True)
    ap.add_argument("--wordbank", default=str(ROOT / "wordbank"))
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--force", action="store_true", help="允许覆盖已有非空的三字段")
    args = ap.parse_args()

    patch = json.loads(Path(args.patch).read_text(encoding="utf-8"))
    wb = Path(args.wordbank)
    errors: list[str] = []
    touched: list[str] = []
    cleared: list[str] = []
    counts = {"form": 0, "collocation": 0, "confusable": 0, "examples": 0, "pos": 0}

    for code, words in patch.items():
        path = wb / f"{code}.json"
        if not path.exists():
            errors.append(f"{code}: 词包不存在 {path}")
            continue
        data = json.loads(path.read_text(encoding="utf-8"))
        index = {w["word"]: w for u in data["units"] for w in u["words"]}

        for word, entry in words.items():
            w = index.get(word)
            if w is None:
                errors.append(f"{code}: 词包里没有「{word}」")
                continue
            for field in FIELDS:
                val = (entry.get(field) or "").strip()
                if not val:
                    continue
                if val == CLEAR:
                    if w.get(field):
                        w[field] = ""
                        cleared.append(f"{code}/{word}/{field}")
                    continue
                bad = [ln for ln in lines_of(val) if "::" not in ln]
                if bad:
                    errors.append(f"{code}/{word}/{field}: 缺 :: 的行 {bad}")
                if w.get(field) and not args.force:
                    errors.append(f"{code}/{word}/{field}: 已有值，未加 --force 不覆盖")
                    continue
                w[field] = val
                counts[field] += 1

            pos = (entry.get("pos") or "").strip()
            if pos:
                if pos not in POS_OK:
                    errors.append(f"{code}/{word}/pos: 「{pos}」不在允许的 14 个词性缩写里")
                else:
                    w["pos"] = pos
                    counts["pos"] += 1

            add_en = lines_of(entry.get("add_example_en", ""))
            add_cn = lines_of(entry.get("add_example_cn", ""))
            if not add_en and not add_cn:
                continue
            if len(add_en) != len(add_cn):
                errors.append(f"{code}/{word}: 新增例句中英行数不等 {len(add_en)} vs {len(add_cn)}")
                continue
            en = lines_of(w.get("example_en", ""))
            cn = lines_of(w.get("example_cn", ""))
            if len(en) != len(cn):
                errors.append(f"{code}/{word}: 现有例句中英行数已不等，先修历史数据")
                continue
            total = en + add_en
            if len(total) > MAX_EXAMPLES:
                errors.append(f"{code}/{word}: 补完 {len(total)} 条，超过上限 {MAX_EXAMPLES}")
                continue
            w["example_en"] = "\n".join(total)
            w["example_cn"] = "\n".join(cn + add_cn)
            counts["examples"] += len(add_en)

        if not args.dry_run:
            path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        touched.append(code)

    if errors:
        print("❌ 校验失败：", file=sys.stderr)
        for e in errors:
            print("  -", e, file=sys.stderr)
        return 1
    print(
        f"{'[dry-run] ' if args.dry_run else ''}词包 {len(touched)} 个 ｜ 词形 {counts['form']} ｜ "
        f"搭配 {counts['collocation']} ｜ 易混 {counts['confusable']} ｜ 词性 {counts['pos']} ｜ "
        f"新增例句 {counts['examples']} 条 ｜ 清空 {len(cleared)} 处"
    )
    for c in cleared:
        print("  清空:", c)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
