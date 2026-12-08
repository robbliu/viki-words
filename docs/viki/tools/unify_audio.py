#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把双套音频（assets/audio 与 wordbank/media）统一成一套。

背景（2026-12-08）：同一批词的 ASR 对照证明 media 侧更准（he/film/call/book/fish
在 media 读对、assets 读错），所以统一方向定为 **media → assets**：

  1. 以每个词条自己登记的 media 音频为源（条目级路径，天然避开 slug 撞名）；
  2. 裁掉首尾静音（复用 trim_audio_silence.FILTER），压到 96k / 24k / 单声道；
  3. 写进 assets/audio/<lang>/<slug>.mp3，并回写 media 源文件，两侧字节一致；
  4. 同一 slug 出现在多本书时取第一份可用的，其余也一起写（保证全库一致）。

例外（EXCLUDE）：slug 有撞名、两套都不对、需要人工合成的，跳过并单独处理
（当前只有 `who`：三年级 who=谁 vs 六年级 WHO=世界卫生组织）。

用法：
  python unify_audio.py --root <repo> [--dry] [--jobs 8]
  python unify_audio.py --root C:\\Users\\robb\\viki\\anki-fork
"""
from __future__ import annotations

import argparse
import concurrent.futures as cf
import json
import re
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import trim_audio_silence as tas  # noqa: E402

EXCLUDE = {"who"}
MIN_AFTER = 0.15
MIN_SHRINK = 0.05


def slugify(w: str) -> str:
    s = w.lower().strip()
    s = s.replace("...", "").replace("…", "")
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    return s or "item"


def collect(root: Path):
    """返回 (slug, lang, media_src, asset_dst) 列表，只保留 media 存在的条目。"""
    wb = root / "docs/viki/wordbank"
    assets = root / "AnkiDroid/src/main/assets/audio"
    rows, missing, excluded = {}, [], set()
    for jf in sorted(wb.glob("*.json")):
        data = json.loads(jf.read_text(encoding="utf-8"))
        for unit in data.get("units", []):
            for w in unit.get("words", []):
                slug = slugify(w.get("word", ""))
                if slug in EXCLUDE:
                    excluded.add(slug)
                    continue
                for lang, key in (("us", "audio_us"), ("uk", "audio_uk")):
                    rel = w.get(key)
                    if not rel:
                        continue
                    src = wb / rel
                    dst = assets / lang / f"{slug}.mp3"
                    if not src.exists():
                        missing.append(str(rel))
                        continue
                    rows.setdefault((slug, lang), []).append((src, dst))
    return [(k[0], k[1], v) for k, v in rows.items()], missing, excluded


def process(item, dry=False):
    slug, lang, pairs = item
    src, dst = pairs[0]
    tmp = dst.with_suffix(".unify.tmp.mp3")
    try:
        tas.trim_one(src, tmp)
    except Exception as e:  # noqa: BLE001
        return slug, lang, "ffmpeg-fail", str(e)
    before = tas.audio_duration(src)
    after = tas.audio_duration(tmp)
    bad = after < MIN_AFTER or (before - after) / max(before, 1e-6) < MIN_SHRINK or after > before
    if bad:
        tmp.unlink(missing_ok=True)
        return slug, lang, "keep-raw", f"{before:.2f}->{after:.2f}"
    if dry:
        tmp.unlink(missing_ok=True)
        return slug, lang, "would-trim", f"{before:.2f}->{after:.2f}"
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.move(str(tmp), str(dst))
    for s, _d in pairs:
        if s.resolve() != dst.resolve():
            shutil.copyfile(dst, s)
    return slug, lang, "trim", f"{before:.2f}->{after:.2f}"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    ap.add_argument("--dry", action="store_true")
    ap.add_argument("--jobs", type=int, default=8)
    ap.add_argument("--report", default="")
    a = ap.parse_args()
    root = Path(a.root)
    items, missing, excluded = collect(root)
    print(f"pairs={len(items)} missing_media={len(missing)} excluded={sorted(excluded)}")
    stats: dict[str, int] = {}
    detail = []
    with cf.ThreadPoolExecutor(max_workers=a.jobs) as ex:
        for slug, lang, kind, info in ex.map(lambda it: process(it, a.dry), items):
            stats[kind] = stats.get(kind, 0) + 1
            if kind in ("keep-raw", "ffmpeg-fail"):
                detail.append({"slug": slug, "lang": lang, "kind": kind, "info": info})
    print("stats", stats)
    if a.report:
        Path(a.report).write_text(
            json.dumps({"stats": stats, "kept": detail, "missing": missing}, ensure_ascii=False, indent=1),
            encoding="utf-8",
        )
        print("report ->", a.report)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
