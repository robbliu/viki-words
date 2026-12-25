#!/usr/bin/env python3
"""把 Downloads\\genimg 的剩余 228 张图接入词库 genimg：统一转 512x512 WebP q82。"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image

SRC = Path(r"C:\Users\robb\Downloads\genimg")
REPO = Path(r"C:\Users\robb\viki\anki-fork")
GENIMG = REPO / "docs/viki/wordbank/genimg"
MANIFEST = REPO / "docs/viki/wordbank/zk_missing_images.json"
URLS = REPO / "docs/viki/wordbank/zk_image_urls.json"
SIZE = 512
QUALITY = 82


def main() -> int:
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    urls = json.loads(URLS.read_text(encoding="utf-8"))
    remaining = [m for m in manifest["missing"] if m["word"] not in urls]

    adopted, skipped, missing = [], [], []
    for m in remaining:
        word = m["word"]
        src = SRC / f"{word}.webp"
        if not src.exists():
            # fallback: png
            alt = SRC / f"{word}.png"
            if alt.exists():
                src = alt
            else:
                missing.append(word)
                continue
        dst = GENIMG / f"{word}.webp"
        img = Image.open(src).convert("RGB")
        if img.size != (SIZE, SIZE):
            if img.width != img.height:
                side = min(img.width, img.height)
                left = (img.width - side) // 2
                top = (img.height - side) // 2
                img = img.crop((left, top, left + side, top + side))
            img = img.resize((SIZE, SIZE), Image.Resampling.LANCZOS)
        img.save(dst, "WEBP", quality=QUALITY, method=6)
        adopted.append((word, dst.stat().st_size // 1024))

    print(f"adopted={len(adopted)} missing={len(missing)}")
    if missing:
        for w in missing:
            print("MISS", w)
    sizes = sorted(adopted, key=lambda x: -x[1])
    print("largest:", sizes[:5])
    print("smallest:", sizes[-5:])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())