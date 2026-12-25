#!/usr/bin/env python3
"""把 zk_image_urls.json 里的生成图下载、裁成 512x512 webp q82，落到 genimg 图池。"""
from __future__ import annotations

import json
import os
import re
import urllib.request
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
WB = ROOT / "wordbank"
GENIMG = WB / "genimg"
RAW = GENIMG / "zk-raw"
MANIFEST = WB / "zk_missing_images.json"
URLS = WB / "zk_image_urls.json"
SIZE = 512
QUALITY = 82

RAW.mkdir(parents=True, exist_ok=True)
GENIMG.mkdir(parents=True, exist_ok=True)


def slugify(word: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", word.lower().strip("_")).strip("_") or "item"


def main() -> int:
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    urls = json.loads(URLS.read_text(encoding="utf-8"))
    slug_by_word = {m["word"]: m["slug"] for m in manifest["missing"]}

    done, skipped, failed = [], [], []
    for word, url in urls.items():
        slug = slug_by_word.get(word, slugify(word))
        # 最终资产名保留原词（空格/连字符/句点/大小写），与 build_apkg_unified 的 word_pool 键一致
        final = GENIMG / f"{word.strip()}.webp"
        if final.exists():
            skipped.append(slug)
            continue
        raw = RAW / f"{slug}.png"
        try:
            urllib.request.urlretrieve(url, raw)
            img = Image.open(raw).convert("RGB")
            if img.size != (SIZE, SIZE):
                canvas = Image.new("RGB", (SIZE, SIZE), "#FFF8F0")
                img.thumbnail((SIZE, SIZE), Image.Resampling.LANCZOS)
                x = (SIZE - img.width) // 2
                y = (SIZE - img.height) // 2
                canvas.paste(img, (x, y))
                img = canvas
            img.save(final, "WEBP", quality=QUALITY, method=6)
            done.append((slug, final.stat().st_size // 1024))
        except Exception as exc:  # noqa: BLE001
            failed.append((word, str(exc)))

    print(f"converted {len(done)}; skipped {len(skipped)}; failed {len(failed)}")
    for slug, kb in done:
        print(f"  {slug}.webp {kb} KB")
    if failed:
        for word, err in failed:
            print(f"  FAIL {word}: {err}")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
