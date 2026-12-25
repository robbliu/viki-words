#!/usr/bin/env python3
from __future__ import annotations

import json
import os
from pathlib import Path

ROOT = Path(r"C:\Users\robb\viki\anki-fork")
LIB = ROOT / "AnkiDroid/src/main/res/raw/viki_library.json"
GEN = ROOT / "docs/viki/wordbank/genimg"
MEDIA = ROOT / "docs/viki/wordbank/media"
BASE = ROOT / "AnkiDroid/src/main/assets/base/images"
NUM_DIRS = [Path(os.environ["USERPROFILE"]) / "viki-build/bcz/img_webp",
            Path(os.environ["USERPROFILE"]) / "viki-build/bcz/img_extracted"]


def variants(w: str) -> list[str]:
    out = []
    base = w.replace("-", " ").replace("  ", " ").strip()
    cands = [w + "s", w + "es", w + "ing", w + "ed", w + "d",
             base.replace(" ", ""), base.replace(" ", "-"),
             w[:-1] if w.endswith("s") and len(w) > 3 else "",
             w[:-2] if w.endswith("es") and len(w) > 4 else "",
             w[:-3] if w.endswith("ing") and len(w) > 5 else "",
             w + "e", w.replace("our", "or"), w.replace("or", "our")]
    for c in cands:
        if c and c != w and c not in out:
            out.append(c)
    return out


def main() -> int:
    wp = {}
    for d in (GEN, MEDIA, BASE):
        for fp in sorted(d.rglob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                wp.setdefault(fp.stem.lower(), fp)
    np = {}
    for d in NUM_DIRS:
        if not d.exists():
            continue
        for fp in sorted(d.glob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                np.setdefault(fp.stem.lower(), fp)
    lib = json.loads(LIB.read_text(encoding="utf-8"))
    E = lib["entries"]
    for b in lib["books"]:
        miss = []
        for i in b.get("entries") or []:
            e = E[i]
            w = (e.get("w") or "").strip()
            lw = w.lower()
            img = wp.get(lw)
            if not img:
                for c in variants(lw):
                    img = wp.get(c)
                    if img:
                        break
            if not img:
                stem = Path(e.get("img") or "").stem.lower()
                if stem:
                    img = np.get(stem)
            if not img:
                miss.append((i, w, e.get("img")))
        if miss:
            print(b["code"], "missing", len(miss))
            for x in miss:
                print("  ", x)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())