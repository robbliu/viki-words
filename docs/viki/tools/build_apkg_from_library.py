#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从 App 索引（viki_library.json）直接打 apkg —— 用于没有 wordbank 源文件的册（百词斩三册）。

图片按「文件名 = 单词」在内置图池 / 分册 media 里匹配，对上就一起塞进包。

用法：
  python tools/build_apkg_from_library.py --codes XSC-LINK-800,XSC-DIEBIAN-PRI,XSC-DIEBIAN-2619
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import genanki

MODEL_NAME = "Viki Words Basic"
MODEL_ID = 1_604_000_001
FIELDS = [
    "Word", "IPA", "POS", "CN", "ExampleEn", "ExampleCn",
    "Image", "AudioUK", "AudioUS", "Syllable", "BookCode", "Unit",
    "IPAUS", "Form", "Collocation", "Confusable",
]

ROOT = Path(__file__).resolve().parents[1]              # docs/viki
LIB = ROOT.parents[1] / "AnkiDroid/src/main/res/raw/viki_library.json"


import re

TAG = re.compile(r"<([^<>]{1,6})>")


def clean(s: str) -> str:
    """索引里的 <美>/<英>/<口> 这类用法标签会被 Anki 当 HTML 吞掉，换成全角括号。"""
    if not s:
        return s
    return TAG.sub(lambda m: f"（{m.group(1)}）", s)


def stable_id(text: str) -> int:
    import zlib
    return zlib.crc32(text.encode("utf-8")) % (1 << 31) + 1_000_000_000


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--library", default=str(LIB))
    ap.add_argument("--templates", default=str(ROOT / "templates/wordorder"))
    ap.add_argument("--out", default="dist")
    ap.add_argument("--codes", required=True, help="逗号分隔的册码")
    ap.add_argument("--image-pool", default="", help="逗号分隔的图片目录")
    args = ap.parse_args()

    lib = json.loads(Path(args.library).read_text(encoding="utf-8"))
    entries = lib["entries"]
    series = {s["id"]: s["name"] for s in lib["series"]}
    tp = Path(args.templates)
    front = (tp / "front.html").read_text(encoding="utf-8")
    back = (tp / "back.html").read_text(encoding="utf-8")
    css = (tp / "styling.css").read_text(encoding="utf-8")
    model = genanki.Model(
        MODEL_ID, MODEL_NAME,
        fields=[{"name": f} for f in FIELDS],
        templates=[{"name": "认词", "qfmt": front, "afmt": back}],
        css=css,
    )

    pool: dict[str, Path] = {}
    dirs = [x.strip() for x in args.image_pool.split(",") if x.strip()]
    if not dirs:
        dirs = [str(ROOT.parents[1] / "AnkiDroid/src/main/assets/base/images"),
                str(ROOT / "wordbank/media")]
    for d in dirs:
        for fp in sorted(Path(d).rglob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                pool.setdefault(fp.stem.lower(), fp)
    print(f"图片池 {len(pool)} 张")

    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    manifest = {"books": []}

    for code in [c.strip() for c in args.codes.split(",") if c.strip()]:
        book = next(b for b in lib["books"] if b["code"] == code)
        deck_name = f"Viki Words::{series.get(book['seriesId'], book['seriesId'])}::{book['name']}"
        deck = genanki.Deck(stable_id(f"deck::{code}"), deck_name)
        units = book.get("units") or [0] * len(book["entries"])
        media: list[Path] = []
        seen: set[str] = set()
        n = 0
        for i, idx in enumerate(book["entries"]):
            e = entries[idx]
            img = pool.get((e.get("w") or "").strip().lower())
            img_name = img.name if img else ""
            if img and img.name not in seen:
                seen.add(img.name)
                media.append(img)
            w = (e.get("w") or "").strip()
            deck.add_note(genanki.Note(
                model=model,
                fields=[
                    w,
                    clean(e.get("ipa", "")),
                    "",
                    clean(e.get("cn", "")),
                    clean(e.get("st", "")),
                    clean(e.get("sc", "")),
                    img_name,
                    "",
                    "",
                    clean(e.get("syl", "")),
                    code,
                    str(units[i] if i < len(units) else 0),
                    clean(e.get("ipa", "")),
                    clean(e.get("fo", "")),
                    clean(e.get("co", "")),
                    clean(e.get("cf", "")),
                ],
                guid=genanki.guid_for(code, w.lower()),
                tags=[code, "百词斩", "词表"],
            ))
            n += 1
        out = out_dir / f"{code}.apkg"
        genanki.Package(deck, media_files=[str(p) for p in media]).write_to_file(str(out))
        manifest["books"].append({
            "code": code, "deck": deck_name, "words": n,
            "media": len(media), "apkg": out.name,
        })
        print(f"{code:18s} -> {out.name:22s} {n:5d} 词  {len(media):5d} media")
    (out_dir / "manifest-bcz.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print("manifest ->", out_dir / "manifest-bcz.json")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
