#!/usr/bin/env python3
"""Viki Words · 词包校验（纯标准库，无第三方依赖）

用法：
    python3 tools/validate_wordbank.py wordbank/
    python3 tools/validate_wordbank.py wordbank/ --strict   # 警告也算失败

校验口径见 docs/SPEC.md §3 与 docs/wordbank/schema.json。
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

CODE_RE = re.compile(r"^([A-Z]{2})-(\d)([AB])$")
# 缩写词（a.m. / p.m. / Excuse me.）带句点，故 id 与 word 允许 '.'
ID_RE = re.compile(r"^([A-Z]{2}-\d[AB])-u(\d+)-([a-z0-9\-'.\u0020]+)$")
LEVEL_BY_GRADE = {1: "PRE", 2: "PRE", 3: "L1", 4: "L1", 5: "L2", 6: "L2", 7: "L3", 8: "L3", 9: "L3"}

errors: list[str] = []
warnings: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warnings.append(msg)


def load_json(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as e:
        err(f"{path.name}: JSON 解析失败 line {e.lineno} col {e.colno}: {e.msg}")
        return None


def check_registry(root: Path) -> dict:
    path = root / "registry.json"
    data = load_json(path)
    if data is None:
        return {}
    books = data.get("books", [])
    codes = Counter(b.get("code") for b in books)
    for code, n in codes.items():
        if n > 1:
            err(f"registry.json: 书码重复 {code} × {n}")
    registry = {}
    for b in books:
        code = b.get("code", "")
        m = CODE_RE.match(code)
        if not m:
            err(f"registry.json: 书码格式非法 {code!r}（应为 XX-NA/NB）")
            continue
        grade = int(m.group(2))
        if b.get("grade") != grade:
            err(f"registry.json: {code} grade 字段与书码不一致（书码 {grade}，字段 {b.get('grade')}）")
        expect_level = LEVEL_BY_GRADE.get(grade)
        if expect_level and b.get("level") != expect_level:
            err(f"registry.json: {code} level 应为 {expect_level}，实际 {b.get('level')}")
        if b.get("term") != (1 if m.group(3) == "A" else 2):
            err(f"registry.json: {code} term 字段与书码不一致")
        registry[code] = b
    return registry


def check_wordbank(path: Path, registry: dict, seen_ids: Counter, seen_words: dict) -> tuple[int, int]:
    data = load_json(path)
    if data is None:
        return 0, 0
    book = data.get("book", {})
    code = book.get("code", "")
    if code != path.stem:
        err(f"{path.name}: book.code={code!r} 与文件名 {path.stem!r} 不一致")
    if code not in registry:
        err(f"{path.name}: 书码 {code!r} 未在 registry.json 登记")
    else:
        for key in ("publisher", "grade", "term", "level"):
            if book.get(key) != registry[code].get(key):
                err(f"{path.name}: {key} 与 registry 不一致（文件 {book.get(key)!r} vs 登记 {registry[code].get(key)!r}）")
    if data.get("schema_version") != "1.0":
        err(f"{path.name}: schema_version 应为 '1.0'")

    units = data.get("units", [])
    if not units:
        err(f"{path.name}: units 为空")
    unit_numbers = Counter(u.get("unit") for u in units)
    for n, c in unit_numbers.items():
        if c > 1:
            err(f"{path.name}: 单元号重复 U{n} × {c}")

    total = 0
    for u in units:
        unit = u.get("unit")
        if not isinstance(unit, int) or unit < 1:
            err(f"{path.name}: 非法 unit {unit!r}")
            continue
        if not u.get("title"):
            warn(f"{path.name} U{unit}: 缺 title")
        for w in u.get("words", []):
            total += 1
            tag = f"{path.name} U{unit} {w.get('word', '?')}"

            wid = w.get("id", "")
            if not ID_RE.match(wid):
                err(f"{tag}: id 格式非法 {wid!r}")
            if wid:
                seen_ids[wid] += 1
                expect = f"{code}-u{unit}-{str(w.get('word', '')).lower()}"
                if wid != expect:
                    err(f"{tag}: id 应为 {expect!r}，实际 {wid!r}")
            seen_words.setdefault(str(w.get("word", "")).lower(), []).append(wid)

            word = w.get("word", "")
            if not word:
                err(f"{tag}: word 为空")
            elif not re.match(r"^[A-Za-z][A-Za-z' .-]*$", word):
                err(f"{tag}: word 含非拉丁字符 {word!r}")
            elif word[0].isupper():
                warn(f"{tag}: word 首字母大写（仅专有名词允许）")

            if not w.get("ipa"):
                err(f"{tag}: 缺 ipa")
            elif not str(w["ipa"]).startswith("/"):
                err(f"{tag}: ipa 需以 / 开头")

            if not w.get("pos"):
                err(f"{tag}: 缺 pos（词性）")

            cn = w.get("cn")
            if not isinstance(cn, list) or not cn or not all(isinstance(x, str) and x.strip() for x in cn):
                err(f"{tag}: cn 需为非空字符串数组")

            if not w.get("example_en"):
                err(f"{tag}: 缺 example_en（例句必填，不得摘抄教材原句）")
            if w.get("example_en") and not w.get("example_cn"):
                warn(f"{tag}: 有英文例句但缺中文")

            tags = w.get("tags") or []
            if not isinstance(tags, list) or not tags:
                err(f"{tag}: tags 为空")
            else:
                if code and code not in tags:
                    err(f"{tag}: tags 缺书码 {code}")
                level = registry.get(code, {}).get("level")
                if level and level not in tags:
                    err(f"{tag}: tags 缺级别 {level}")

            for fld in ("image", "audio_uk", "audio_us"):
                rel = w.get(fld)
                if rel and not (path.parent / rel).exists():
                    warn(f"{tag}: {fld} 指向的文件不存在 {rel}")
    return len(units), total


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("root", nargs="?", default="wordbank")
    ap.add_argument("--strict", action="store_true", help="警告也视为失败")
    args = ap.parse_args()
    root = Path(args.root)
    if not root.is_dir():
        print(f"目录不存在: {root}", file=sys.stderr)
        return 2

    registry = check_registry(root)
    seen_ids: Counter = Counter()
    seen_words: dict = {}
    books = 0
    units_sum = 0
    words_sum = 0
    for path in sorted(root.glob("*.json")):
        if path.name in {"registry.json"} or path.name.startswith("_"):
            continue
        u, w = check_wordbank(path, registry, seen_ids, seen_words)
        books += 1
        units_sum += u
        words_sum += w

    for wid, c in seen_ids.items():
        if c > 1:
            err(f"全局 id 重复 {wid} × {c}")
    for word, ids in seen_words.items():
        if len(ids) > 1 and word:
            warn(f"词 {word!r} 在多个位置出现（{len(ids)} 处），确认不是重复录入: {ids[:4]}")

    print(f"书 {books} 本 / 单元 {units_sum} 个 / 词条 {words_sum} 条")
    for w in warnings:
        print(f"WARN  {w}")
    for e in errors:
        print(f"ERROR {e}")
    print(f"\n结果：{len(errors)} error, {len(warnings)} warning")
    return 1 if errors or (args.strict and warnings) else 0


if __name__ == "__main__":
    raise SystemExit(main())
