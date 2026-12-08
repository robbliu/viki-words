#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""字体阶梯守门（UI_SPEC §4 硬约束的机器检查）。

只查三件事，全部是"一眼能看出违规"的硬规则：

  1. 页面里写字号字面值：`fontSize = 12.sp` —— 必须用 MaterialTheme.vikiType.token。
     白名单只有 VikiTheme.kt（token 定义处）。
  2. 出现非三档字重：`FontWeight.Medium / SemiBold / Light / Thin / Black / W600 / W500 ...`。
     只允许 Normal(400) / Bold(700) / ExtraBold(800)。
  3. 裸用已删除的旧 token：`vikiType.h1 / caption / definition ...`（第 5 步清理后应全部为 0）。

用法：
  python font_lint.py --root <repo>        # 违规 → 退出码 1，并打印行号
  python font_lint.py --root <repo> --warn # 只警告，不阻断

设计口径见 docs/viki/docs/UI_SPEC.md §4。
"""
import argparse, glob, os, re, sys

UI_DIR = os.path.join("AnkiDroid", "src", "main", "java", "com", "ichi2", "anki", "viki", "ui")

WHITELIST_FILES = {"VikiTheme.kt"}

# 已删除的旧 token：出现即违规（新的 9 档见 UI_SPEC §4）
LEGACY_TOKENS = [
    "wordLarge", "wordMedium", "pageTitle", "definition", "exampleEn",
    "exampleCn", "ipa", "caption", "ratingHint",
    "h1", "h2", "h3", "h4", "h5", "b1", "b2", "b3",
]

BAD_WEIGHTS = re.compile(
    r"FontWeight\.(?:Medium|SemiBold|Light|Thin|Black|W[1-9]00|ExtraLight)\b"
)
FS_LITERAL = re.compile(r"fontSize\s*=\s*\d+(?:\.\d+)?\s*\.\s*sp")
LEGACY_USE = re.compile(r"vikiType\.(" + "|".join(LEGACY_TOKENS) + r")\b")

# 注释里出现不算（简单剥离 // 与 /* */ 行内内容）
LINE_COMMENT = re.compile(r"//.*")


def scan(path):
    hits = []
    with open(path, encoding="utf-8") as f:
        for no, raw in enumerate(f, 1):
            line = LINE_COMMENT.sub("", raw)
            m = FS_LITERAL.search(line)
            if m:
                hits.append((no, "FONT-SIZE-LITERAL", m.group(0), raw.strip()))
            m = BAD_WEIGHTS.search(line)
            if m:
                hits.append((no, "FONT-WEIGHT", m.group(0), raw.strip()))
            m = LEGACY_USE.search(line)
            if m:
                hits.append((no, "LEGACY-TOKEN", m.group(0), raw.strip()))
    return hits


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True, help="仓库根目录")
    ap.add_argument("--warn", action="store_true", help="只警告不阻断")
    args = ap.parse_args()

    ui = os.path.join(args.root, UI_DIR)
    if not os.path.isdir(ui):
        print(f"[font-lint] 找不到 UI 目录：{ui}", file=sys.stderr)
        return 2

    total = 0
    for path in sorted(glob.glob(os.path.join(ui, "*.kt"))):
        name = os.path.basename(path)
        if name in WHITELIST_FILES:
            continue
        hits = scan(path)
        if not hits:
            continue
        rel = os.path.relpath(path, args.root).replace(os.sep, "/")
        for no, kind, frag, text in hits:
            print(f"[font-lint] {rel}:{no}  {kind}  {frag}   | {text[:110]}")
            total += 1

    if total == 0:
        print("[font-lint] OK：页面无字号字面值、无第四种字重、无旧 token")
        return 0

    print(f"[font-lint] 共 {total} 处违规（口径见 docs/viki/docs/UI_SPEC.md §4）")
    return 0 if args.warn else 1


if __name__ == "__main__":
    sys.exit(main())
