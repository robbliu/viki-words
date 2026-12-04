#!/usr/bin/env python3
"""Viki Words · 词包 → apkg（M1 阶段可独立于 App 运行）

用法：
    pip3 install -r tools/requirements.txt
    python3 tools/build_apkg.py --wordbank wordbank --templates templates/wordorder --out dist

产物：
    dist/<书码>.apkg        每册一个包，牌组层级 Viki Words::北京版::一年级上
    dist/manifest.json      生成清单（词数 / 内容哈希 / note type）

设计要点：
- note type / deck id 固定（由字符串哈希得到），重复生成不产生重复牌组
- guid 由词条 id 派生，词条 id 不改则学习进度不丢
- apkg 可在官方 AnkiDroid 直接导入，用于 M1 的模板验收
"""
from __future__ import annotations

import argparse
import hashlib
import json
import zlib
from pathlib import Path

import genanki

MODEL_NAME = "Viki Words Basic"
MODEL_ID = 1_604_000_001  # Viki Words 专用，勿与他人冲突

FIELDS = [
    "Word", "IPA", "POS", "CN", "ExampleEn", "ExampleCn",
    "Image", "AudioUK", "AudioUS", "Syllable", "BookCode", "Unit",
    "IPAUS", "Form", "Collocation", "Confusable",
]

GRADE_CN = {1: "一年级", 2: "二年级", 3: "三年级", 4: "四年级", 5: "五年级",
            6: "六年级", 7: "七年级", 8: "八年级", 9: "九年级"}
TERM_CN = {1: "上", 2: "下"}


def stable_id(text: str) -> int:
    return zlib.crc32(text.encode("utf-8")) % (1 << 31) + 1_000_000_000


def build_model(front: str, back: str, css: str) -> genanki.Model:
    return genanki.Model(
        MODEL_ID,
        MODEL_NAME,
        fields=[{"name": f} for f in FIELDS],
        templates=[{"name": "认词", "qfmt": front, "afmt": back}],
        css=css,
    )


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", default="wordbank")
    ap.add_argument("--templates", default="templates/wordorder")
    ap.add_argument("--out", default="dist")
    args = ap.parse_args()

    wb_dir = Path(args.wordbank)
    tp_dir = Path(args.templates)
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)

    front = (tp_dir / "front.html").read_text(encoding="utf-8")
    back = (tp_dir / "back.html").read_text(encoding="utf-8")
    css = (tp_dir / "styling.css").read_text(encoding="utf-8")
    model = build_model(front, back, css)

    manifest = {"model": MODEL_NAME, "model_id": MODEL_ID, "books": []}

    for path in sorted(wb_dir.glob("*.json")):
        if path.name == "registry.json" or path.name.startswith("_"):
            continue
        data = json.loads(path.read_text(encoding="utf-8"))
        book = data["book"]
        code = book["code"]
        publisher = book["publisher"]
        grade_cn = GRADE_CN.get(book["grade"], f'{book["grade"]}年级')
        deck_name = f"Viki Words::{publisher}::{grade_cn}{TERM_CN[book['term']]}"
        deck = genanki.Deck(stable_id(f"deck::{code}"), deck_name)

        media: list[Path] = []
        unit_titles = {}
        n_notes = 0
        for unit in data["units"]:
            n = unit["unit"]
            unit_titles[n] = unit.get("title", "")
            for w in unit["words"]:
                cn = "\n".join(w.get("cn") or [])
                note = genanki.Note(
                    model=model,
                    fields=[
                        w.get("word", ""),
                        w.get("ipa", ""),
                        w.get("pos", ""),
                        cn,
                        w.get("example_en", ""),
                        w.get("example_cn", ""),
                        f'{Path(w["image"]).name}' if w.get("image") and (wb_dir / w["image"]).exists() else "",
                        f"[sound:{Path(w['audio_uk']).name}]" if w.get("audio_uk") else "",
                        f"[sound:{Path(w['audio_us']).name}]" if w.get("audio_us") else "",
                        w.get("syllable", ""),
                        code,
                        str(n),
                        w.get("ipa_us", ""),
                        w.get("form", ""),
                        w.get("collocation", ""),
                        w.get("confusable", ""),
                    ],
                    guid=genanki.guid_for(code, w.get("id", "")),
                    tags=[t for t in (w.get("tags") or []) if isinstance(t, str)],
                )
                deck.add_note(note)
                n_notes += 1
                for fld in ("image", "audio_uk", "audio_us"):
                    rel = w.get(fld)
                    if rel:
                        p = wb_dir / rel
                        if p.exists():
                            media.append(p)

        apkg_path = out_dir / f"{code}.apkg"
        seen, uniq = set(), []
        for p in media:
            if p.name in seen:
                continue
            seen.add(p.name)
            uniq.append(p)
        genanki.Package(deck, media_files=[str(p) for p in uniq]).write_to_file(str(apkg_path))

        sha = hashlib.sha256(apkg_path.read_bytes()).hexdigest()[:16]
        manifest["books"].append({
            "code": code,
            "deck": deck_name,
            "deck_id": stable_id(f"deck::{code}"),
            "units": len(data["units"]),
            "unit_titles": unit_titles,
            "words": n_notes,
            "media": len(uniq),
            "apkg": apkg_path.name,
            "sha256_16": sha,
            "sample": bool(book.get("sample")),
        })
        print(f"{code:8s} -> {apkg_path.name:12s} {n_notes:4d} 词  {len(uniq):3d} media  deck={deck_name}")

    (out_dir / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"\nmanifest -> {out_dir / 'manifest.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
