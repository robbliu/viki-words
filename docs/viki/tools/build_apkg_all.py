#!/usr/bin/env python3
"""把全部词包合成一个 apkg（多牌组一次导入）

用法：python3 tools/build_apkg_all.py --out dist
产物：dist/VikiWords-全库.apkg
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import genanki

from build_apkg import (
    FIELDS, GRADE_CN, MODEL_ID, MODEL_NAME, TERM_CN, build_model, stable_id,
)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", default="wordbank")
    ap.add_argument("--templates", default="templates/wordorder")
    ap.add_argument("--out", default="dist")
    ap.add_argument("--name", default="VikiWords-全库.apkg")
    args = ap.parse_args()

    wb_dir = Path(args.wordbank)
    tp_dir = Path(args.templates)
    out_dir = Path(args.out)

    model = build_model(
        (tp_dir / "front.html").read_text(encoding="utf-8"),
        (tp_dir / "back.html").read_text(encoding="utf-8"),
        (tp_dir / "styling.css").read_text(encoding="utf-8"),
    )

    decks = []
    media: list = []
    total = 0
    for path in sorted(wb_dir.glob("*.json")):
        if path.name == "registry.json" or path.name.startswith("_"):
            continue
        data = json.loads(path.read_text(encoding="utf-8"))
        book = data["book"]
        code = book["code"]
        grade_cn = GRADE_CN.get(book["grade"], f'{book["grade"]}年级')
        name = f"Viki Words::{book['publisher']}::{grade_cn}{TERM_CN[book['term']]}"
        deck = genanki.Deck(stable_id(f"deck::{code}"), name)
        n = 0
        for unit in data["units"]:
            for w in unit["words"]:
                deck.add_note(genanki.Note(
                    model=model,
                    fields=[
                        w.get("word", ""), w.get("ipa", ""), w.get("pos", ""),
                        "\n".join(w.get("cn") or []),
                        w.get("example_en", ""), w.get("example_cn", ""),
                        f'{Path(w["image"]).name}' if w.get("image") and (wb_dir / w["image"]).exists() else "",
                        f"[sound:{Path(w['audio_uk']).name}]" if w.get("audio_uk") else "",
                        f"[sound:{Path(w['audio_us']).name}]" if w.get("audio_us") else "",
                        w.get("syllable", ""), code, str(unit["unit"]),
                        w.get("ipa_us", ""),
                        w.get("form", ""),
                        w.get("collocation", ""),
                        w.get("confusable", ""),
                    ],
                    guid=genanki.guid_for(code, w.get("id", "")),
                    tags=[t for t in (w.get("tags") or []) if isinstance(t, str)],
                ))
                for fld in ("image", "audio_uk", "audio_us"):
                    rel = w.get(fld)
                    if rel:
                        fp = wb_dir / rel
                        if fp.exists():
                            media.append(str(fp))
                n += 1
        if n == 0:
            continue
        decks.append(deck)
        total += n
        print(f"{code:8s} {n:4d} 词  {name}")

    # 同一文件名可能出现在多册（如 school 同时属于 BASE 与 BJ-1A），apkg 内必须去重
    seen, uniq = set(), []
    for m in media:
        n = Path(m).name
        if n in seen:
            continue
        seen.add(n)
        uniq.append(m)

    out = out_dir / args.name
    genanki.Package(decks, media_files=uniq).write_to_file(str(out))
    print(f"\n{len(decks)} decks / {total} notes / {len(uniq)} media(去重后) -> {out} ({out.stat().st_size/1024:.1f} KB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
