#!/usr/bin/env python3
"""把词库（wordbank/*.json）的例句与三字段回灌到 App 内置搜索资产 viki_library.json

为什么要做：搜索/只读卡虽然优先按词回 note 取整条，但 collection 里没有该词 note 时
（未导入某册、或新装的机器）会回落到资产，而资产一直是「1 例句 + 无三字段」的老口径。

同步口径：
- st / sc：三条例句按 \\n 拼接（与 note ExampleEn/ExampleCn 同构，parseSheetExamples 直接能切）
- fo / co / cf：新增字段，分别对应 note 的 词形 / 常搭配 / 易混（同样 \\n 分隔、英文::中文）
- is：image_sentence，例句配图只绑定到明确匹配的那一句（没有就清空，界面对不上图就不显示）；
  已登记 is 的词条同时把 img 对齐词库词图，避免资产回落时又读到旧图（如 2292.webp）
- 其余字段只改 st/sc/fo/co/cf + ipa；w / cn / en / syl / img（未登记 is 的词条）一律不动
  （ipa 以词库为准，2026-12-08 起覆盖，否则 a.m. / wind 这类人工改过音标的词条，
  卡面还显示旧词典口径，和音频不一致）

用法：
    py -3 tools/sync_library.py --dry-run
    py -3 tools/sync_library.py
"""
from __future__ import annotations

import argparse
import glob
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LIB = os.path.join(ROOT, "..", "..", "AnkiDroid", "src", "main", "res", "raw", "viki_library.json")
WB_DIR = os.path.join(ROOT, "wordbank")


def load_wordbank() -> dict[str, dict]:
    out: dict[str, dict] = {}
    for path in sorted(glob.glob(os.path.join(WB_DIR, "*.json"))):
        name = os.path.basename(path)
        if name == "registry.json" or name.startswith("_"):
            continue
        data = json.load(open(path, encoding="utf-8"))
        for unit in data.get("units", []):
            for w in unit.get("words", []):
                key = (w.get("word") or "").strip().lower()
                if key:
                    out.setdefault(key, w)
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--library", default=LIB)
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--only-image-sentence", action="store_true", help="只同步 is（句级配图绑定），不动例句/音标/三字段")
    args = ap.parse_args()

    lib_path = os.path.abspath(args.library)
    lib = json.load(open(lib_path, encoding="utf-8"))
    wb = load_wordbank()

    ex_changed = 0
    field_added = 0
    ipa_changed = 0
    img_sentence_changed = 0
    img_changed = 0
    skipped = []
    for e in lib["entries"]:
        key = (e.get("w") or "").strip().lower()
        w = wb.get(key)
        if not w:
            continue
        en_lines = [x for x in (w.get("example_en") or "").split("\n") if x.strip()]
        cn_lines = [x for x in (w.get("example_cn") or "").split("\n") if x.strip()]
        if len(en_lines) != len(cn_lines):
            skipped.append((key, "中英行数不等"))
            continue
        if not en_lines:
            continue
        if not args.only_image_sentence:
            st, sc = "\n".join(en_lines), "\n".join(cn_lines)
            if e.get("st") != st or e.get("sc") != sc:
                ex_changed += 1
                e["st"], e["sc"] = st, sc
            for src, dst in (("form", "fo"), ("collocation", "co"), ("confusable", "cf")):
                val = (w.get(src) or "").strip()
                if not val:
                    continue
                if e.get(dst) != val:
                    if dst not in e:
                        field_added += 1
                    e[dst] = val

            ipa = (w.get("ipa") or w.get("ipa_us") or "").strip()
            if ipa and e.get("ipa") != ipa:
                ipa_changed += 1
                e["ipa"] = ipa

        # 句级配图：只有词库明确登记且能在例句里原样找到的句子才绑定；
        # 没登记/对不上就移除旧绑定，避免旧数据让不匹配的句子又挂上单词图。
        img_sentence = (w.get("image_sentence") or "").strip()
        if img_sentence and img_sentence not in [x.strip() for x in en_lines]:
            skipped.append((key, f"image_sentence 不在例句中：{img_sentence}"))
            img_sentence = ""
        if img_sentence:
            if e.get("is") != img_sentence:
                img_sentence_changed += 1
                e["is"] = img_sentence
            img = os.path.basename((w.get("image") or "").strip())
            if img and e.get("img") != img:
                img_changed += 1
                e["img"] = img
        elif "is" in e:
            img_sentence_changed += 1
            e.pop("is", None)

    print(
        f"[{'dry-run' if args.dry_run else 'write'}] 资产词条 {len(lib['entries'])} ｜ "
        f"例句改写 {ex_changed} ｜ 音标改写 {ipa_changed} ｜ 三字段新写 {field_added} ｜ "
        f"句图绑定改写 {img_sentence_changed} ｜ 词图对齐 {img_changed} ｜ 跳过 {len(skipped)}"
    )
    if skipped:
        print("跳过明细：", skipped[:10])

    if not args.dry_run:
        with open(lib_path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(lib, f, ensure_ascii=False, indent=1)
        print(f"写出 {lib_path} ({os.path.getsize(lib_path)/1024:.1f} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
