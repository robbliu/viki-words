#!/usr/bin/env python3
"""把「全部册」打成 ONE 个 apkg（一份，谁也别再拆包）

数据源：AnkiDroid/src/main/res/raw/viki_library.json（21 册 + 全部词条 + 单元号）
配图：先按单词名找（wordbank/media、base/images），找不到再按词条 img 里的数字名找（viki-build/bcz/img_webp）
音频：不写进 note（App 按单词名解析 assets/audio 下的 uk/us），避免包体翻倍与音标口径打架

用法：
    python3 tools/build_apkg_unified.py --out dist
产物：
    dist/VikiWords-全库-一份.apkg
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path

import genanki

from build_apkg import FIELDS, MODEL_ID, MODEL_NAME
from build_apkg_from_library import clean

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_LIB = ROOT.parents[1] / "AnkiDroid/src/main/res/raw/viki_library.json"
DEFAULT_TP = ROOT / "templates/wordorder"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--library", default=str(DEFAULT_LIB))
    ap.add_argument("--templates", default=str(DEFAULT_TP))
    ap.add_argument("--out", default=str(ROOT / "dist"))
    ap.add_argument("--name", default="VikiWords-全库-一份.apkg")
    ap.add_argument(
        "--word-image-dirs",
        default=str(ROOT / "wordbank/media") + "," + str(ROOT.parents[1] / "AnkiDroid/src/main/assets/base/images"),
        help="按单词名匹配的图片目录（逗号分隔）",
    )
    ap.add_argument(
        "--numeric-image-dirs",
        default=str(Path(os.environ.get("USERPROFILE", "")) / "viki-build/bcz/img_webp")
        + "," + str(Path(os.environ.get("HOME", "")) / "viki-build/bcz/img_webp"),
        help="按词条 img 数字名匹配的图片目录",
    )
    args = ap.parse_args()

    lib = json.loads(Path(args.library).read_text(encoding="utf-8"))
    entries = lib["entries"]
    series = {s["id"]: s["name"] for s in lib["series"]}
    tp = Path(args.templates)

    word_pool: dict[str, Path] = {}
    for d in [x.strip() for x in args.word_image_dirs.split(",") if x.strip()]:
        p = Path(d)
        if not p.exists():
            continue
        for fp in sorted(p.rglob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                word_pool.setdefault(fp.stem.lower(), fp)
    num_pool: dict[str, Path] = {}
    for d in [x.strip() for x in args.numeric_image_dirs.split(",") if x.strip()]:
        p = Path(d)
        if not p.exists():
            continue
        for fp in sorted(p.glob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                num_pool.setdefault(fp.stem.lower(), fp)
    print(f"单词名图池 {len(word_pool)} 张；数字名图池 {len(num_pool)} 张")

    # 例句兜底：词库里还是单条的，用 wordbank 的三条版（同一单词）
    ex_pool: dict[str, tuple[str, str]] = {}
    for p in sorted((ROOT / "wordbank").glob("*.json")):
        if p.name == "registry.json" or p.name.startswith("_"):
            continue
        d = json.loads(p.read_text(encoding="utf-8"))
        if "units" not in d:
            continue
        for u in d.get("units", []):
            for it in u.get("words", []):
                en = (it.get("example_en") or "").strip()
                if len(en.split("\n")) >= 3:
                    ex_pool.setdefault(it["word"].strip().lower(), (en, (it.get("example_cn") or "").strip()))
    print(f"三条例句候补 {len(ex_pool)} 词")

    model = genanki.Model(
        MODEL_ID,
        MODEL_NAME,
        fields=[{"name": f} for f in FIELDS],
        templates=[{"name": "认词",
                    "qfmt": (tp / "front.html").read_text(encoding="utf-8"),
                    "afmt": (tp / "back.html").read_text(encoding="utf-8")}],
        css=(tp / "styling.css").read_text(encoding="utf-8"),
    )

    decks = []
    media: list[str] = []
    media_seen: set[str] = set()
    total_notes = 0
    total_books = 0
    img_missing = 0
    one_line = 0

    def note_for(code: str, unit: int, e: dict, tags: list[str]) -> genanki.Note:
        nonlocal img_missing, one_line
        w = (e.get("w") or "").strip()
        img = word_pool.get(w.lower())
        if not img:
            stem = Path(e.get("img") or "").stem.lower()
            if stem:
                img = num_pool.get(stem)
        img_name = img.name if img else ""
        if not img:
            img_missing += 1
        elif img_name not in media_seen:
            media_seen.add(img_name)
            media.append(str(img))
        st = (e.get("st") or "").strip()
        sc = (e.get("sc") or "").strip()
        if len(st.split("\n")) < 3:
            alt = ex_pool.get(w.lower())
            if alt:
                st, sc = alt
        if len(st.split("\n")) < 3:
            one_line += 1
        return genanki.Note(
            model=model,
            fields=[
                w,
                clean(e.get("ipa", "")),
                "",
                clean(e.get("cn", "")),
                clean(st),
                clean(sc),
                img_name,
                "",
                "",
                clean(e.get("syl", "")),
                code,
                str(unit),
                clean(e.get("ipa", "")),
                clean(e.get("fo", "")),
                clean(e.get("co", "")),
                clean(e.get("cf", "")),
            ],
            guid=genanki.guid_for(code, w.lower()),
            tags=tags + [code],
        )

    for book in lib["books"]:
        idxs = book.get("entries") or []
        if not idxs:
            print(f"{book['code']:18s} 空册，跳过")
            continue
        deck_name = f"Viki Words::{series.get(book['seriesId'], book['seriesId'])}::{book['name']}"
        deck = genanki.Deck(genanki_dummy_id(book["code"]), deck_name)
        units = book.get("units") or [0] * len(idxs)
        n = 0
        b_img_missing = 0
        b_one_line = 0
        for i, idx in enumerate(idxs):
            before_missing = img_missing
            before_one = one_line
            deck.add_note(note_for(book["code"], units[i] if i < len(units) else 0, entries[idx], []))
            if img_missing > before_missing:
                b_img_missing += 1
            if one_line > before_one:
                b_one_line += 1
            n += 1
        decks.append(deck)
        total_notes += n
        total_books += 1
        print(f"{book['code']:18s} {n:5d} 词  缺图{b_img_missing:3d}  例句不足3条{b_one_line:4d}  -> {deck_name}")

    # 基础词（155）另立一册，别和教材混
    base_path = ROOT.parents[1] / "AnkiDroid/src/main/assets/base_words.json"
    if base_path.exists():
        base = json.loads(base_path.read_text(encoding="utf-8"))
        deck = genanki.Deck(genanki_dummy_id("BASE"), "Viki Words::基础词::小学高频")
        n = 0
        for it in base.get("items", []):
            e = {
                "w": it.get("word", ""), "ipa": it.get("ipa", ""), "cn": it.get("cn", ""),
                "syl": it.get("syllable", ""), "img": it.get("image", ""),
                "st": it.get("example_en", ""), "sc": it.get("example_cn", ""),
            }
            deck.add_note(note_for("BASE", 0, e, ["基础词"]))
            n += 1
        decks.append(deck)
        total_notes += n
        total_books += 1
        print(f"{'BASE':18s} {n:5d} 词  -> Viki Words::基础词::小学高频")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    pkg = out / args.name
    genanki.Package(decks, media_files=media).write_to_file(str(pkg))
    print(
        f"\n一份包：{total_books} 册 / {total_notes} 条 / {len(media)} media"
        f" / 缺图 {img_missing} / 例句不足3条 {one_line}"
    )
    print(f"-> {pkg}  ({pkg.stat().st_size / 1e6:.1f} MB)")
    return 0


def genanki_dummy_id(code: str) -> int:
    import zlib

    return zlib.crc32(f"deck::{code}".encode("utf-8")) % (1 << 31) + 1_000_000_000


if __name__ == "__main__":
    raise SystemExit(main())
