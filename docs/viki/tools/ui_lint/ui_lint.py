#!/usr/bin/env python3
"""Viki UI 结构守门（批 4-2）——纯 stdlib，毫秒级，进 build-pc.ps1 闸门。

三条规则（口径见 docs/viki/docs/UI_SPEC.md §6.2 / §6.2.1 / §10）：

  BTN_HEIGHT  按钮高度写死成非令牌数字。
              只允许 56（弹层按钮）/ 64（次按钮）/ 76（主按钮），其它数字一律报。
              例如 `height = 52.dp` —— 全站唯一的第三种高度，批 2 就是从这儿来的。

  PRACTICE_ROW  手拼「主 + 次」两枚按钮的 Row。
              同一操作必须同一呈现，两枚并排只能走 VikiPracticeActionBar
              （它内部就是 1.15 : 1 主次同高 76 + 间距 12）。

  TEXT_LINK   中文文案里挂 `›` 的文字链（「去看看 ›」这类）。
              状态要写状态词（待复习 / 在学），不要让人猜箭头能不能点。
              单独一枚 `"›"` 作行尾 chevron 是允许的。

  QUIZ_PANE_SPEAK   `QuizPane(...)` 又被传两个参数（speak, content）。
              2026-12-10 起 QuizPane 只收一个 content，题面喇叭走 AroundSpeakerText
              的「四周型环绕」；两参形式就是回到「48dp 专用槽位」旧口径（§9.13、附录 E.5）。

用法：
    python ui_lint.py --root <repo 根>
退出码 0 = 全过；1 = 有违规（有 --no-color 时输出不染色）。
"""

import argparse
import os
import re
import sys

# 按钮高度的合法值（§6.2：主 76 / 次 64 / 弹层按钮 56）
ALLOWED_BTN_HEIGHTS = {56.0, 64.0, 76.0}

HEIGHT_RE = re.compile(r"\bheight\s*=\s*([0-9]+(?:\.[0-9]+)?)\.dp\b")
CJK_RE = re.compile(r"[\u4e00-\u9fff]")
CHEVRON = "\u203a"  # ›


def iter_kotlin(root):
    src = os.path.join(root, "AnkiDroid", "src", "main", "java", "com", "ichi2", "anki", "viki")
    for dirpath, _dirnames, filenames in os.walk(src):
        for fn in filenames:
            if fn.endswith(".kt"):
                yield os.path.join(dirpath, fn)


def strip_line_comment(line):
    """去掉 `//` 行注释；不碰带 `://` 的行（URL 里也有 //）。"""
    if "://" in line:
        return line
    idx = line.find("//")
    return line[:idx] if idx >= 0 else line


def find_row_blocks(lines):
    """返回 [(start_line_idx, end_line_idx)]，按大括号配对粗匹配 `Row(` 开头的那一行。"""
    blocks = []
    depth = 0
    start = None
    for i, raw in enumerate(lines):
        code = strip_line_comment(raw)
        if start is None:
            if re.match(r"^\s*Row\(", raw):
                start = i
                depth = 0
                # 本行可能先不开花括号
                depth += code.count("{") - code.count("}")
                if depth <= 0 and "{" not in code:
                    continue
                if depth <= 0:
                    blocks.append((start, i))
                    start = None
            continue
        depth += code.count("{") - code.count("}")
        if depth <= 0:
            blocks.append((start, i))
            start = None
    return blocks


def lint_file(path, rel):
    problems = []
    with open(path, encoding="utf-8", errors="replace") as fh:
        raw_text = fh.read()
        lines = raw_text.splitlines()

    for i, raw in enumerate(lines):
        n = i + 1
        code = strip_line_comment(raw)

        # BTN_HEIGHT：只查按钮高度这种命名参数，不碰 Spacer / .height( 这类尺寸
        m = HEIGHT_RE.search(code)
        if m:
            val = float(m.group(1))
            if val not in ALLOWED_BTN_HEIGHTS:
                problems.append(
                    (
                        rel,
                        n,
                        "BTN_HEIGHT",
                        "按钮高度 %g dp 不在令牌档（只允许 56/64/76，见 §6.2）" % val,
                    )
                )

        # TEXT_LINK：中文 + › 同时出现在同一个字符串里
        if CHEVRON in code and '"' in code:
            for mstr in re.finditer(r'"([^"]*)"', code):
                body = mstr.group(1)
                if CHEVRON in body and CJK_RE.search(body):
                    problems.append(
                        (rel, n, "TEXT_LINK", "文案里挂 › 文字链：%s（改写成状态词）" % body)
                    )
                    break

    # QUIZ_PANE_SPEAK：QuizPane 调用里出现顶层逗号（= 又传了 speak 参数）
    for m in re.finditer(r"QuizPane\s*\(", raw_text):
        start = m.end()
        depth = 1
        i = start
        while i < len(raw_text) and depth > 0:
            ch = raw_text[i]
            if ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
            i += 1
        args = raw_text[start : i - 1].strip().rstrip(",")
        if not args.strip():
            continue
        # 顶层逗号判定：跳过嵌套括号/字符串里的逗号
        depth2 = 0
        top_commas = 0
        in_str = False
        for ch in args:
            if ch == '"':
                in_str = not in_str
            if in_str:
                continue
            if ch in "([{":
                depth2 += 1
            elif ch in ")]}":
                depth2 -= 1
            elif ch == "," and depth2 == 0:
                top_commas += 1
        if top_commas == 0:
            continue
        # 函数声明本身（`fun QuizPane(`，允许签名跨行）不是调用
        if re.search(r"\bfun\s+$", raw_text[max(0, m.start() - 80) : m.start()]):
            continue
        n = raw_text.count("\n", 0, m.start()) + 1
        problems.append(
            (
                rel,
                n,
                "QUIZ_PANE_SPEAK",
                "QuizPane 被传了 %d 个参数：2026-12-10 起只收 content，题面喇叭走 AroundSpeakerText（§9.13）"
                % (top_commas + 1),
            )
        )

    # PRACTICE_ROW：一个 Row 块里同时出现主按钮与次按钮
    for (s, e) in find_row_blocks(lines):
        block = "\n".join(strip_line_comment(x) for x in lines[s : e + 1])
        if "VikiPrimaryButton(" in block and "VikiSecondaryButton(" in block:
            if "weight(1.15f)" in block:  # 组件本体（VikiPracticeActionBar）
                continue
            problems.append(
                (
                    rel,
                    s + 1,
                    "PRACTICE_ROW",
                    "手拼「主 + 次」按钮 Row：改用 VikiPracticeActionBar（§6.2.1）",
                )
            )
    return problems


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True, help="仓库根目录")
    args = ap.parse_args()

    all_problems = []
    scanned = 0
    for path in iter_kotlin(args.root):
        scanned += 1
        rel = os.path.relpath(path, args.root).replace("\\", "/")
        all_problems.extend(lint_file(path, rel))

    for rel, n, rule, msg in all_problems:
        print("%s:%d  [%s]  %s" % (rel, n, rule, msg))
    if all_problems:
        print("\nui_lint: %d 条违规（扫了 %d 个 .kt）。口径见 docs/viki/docs/UI_SPEC.md §6.2 / §6.2.1 / §10" % (len(all_problems), scanned))
        return 1
    print("ui_lint: 0 条违规（扫了 %d 个 .kt）" % scanned)
    return 0


if __name__ == "__main__":
    sys.exit(main())
