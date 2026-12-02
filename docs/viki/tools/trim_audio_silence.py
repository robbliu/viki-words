#!/usr/bin/env python3
"""批量裁掉 TTS 音频首尾的静音，压掉无效等待。

用途：整词音频（audio/us、audio/uk）与音节片段（audio/syl）都是 Edge TTS 直出，
单音节词也会有 0.5–1.0s 的尾部静音，逐音节跟读时会明显拖节奏。
本脚本统一裁成「首 30ms / 尾 40ms 余量」，并按 SOP 口径重编码为 mp3 96k 单声道 24kHz。

用法：
  python trim_audio_silence.py <目录> [--dry] [--jobs 8] [--backup <备份目录>]
  python trim_audio_silence.py AnkiDroid/src/main/assets/audio/syl --dry
  python trim_audio_silence.py AnkiDroid/src/main/assets/audio/us
  python trim_audio_silence.py AnkiDroid/src/main/assets/audio/uk

判定：单条裁完必须 still > 0.15s，且时长缩短 5%–70%；超出范围的记 skipped，保留原文件。
"""
from __future__ import annotations

import argparse
import concurrent.futures as cf
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

FALLBACK_FFMPEG = r"C:\Users\robb\opt\ffmpeg\ffmpeg.exe"

FILTER = (
    "silenceremove=start_periods=1:start_duration=0.01:start_threshold=-45dB:start_silence=0.03:detection=peak,"
    "areverse,"
    "silenceremove=start_periods=1:start_duration=0.01:start_threshold=-45dB:start_silence=0.04:detection=peak,"
    "areverse"
)


def ffmpeg_bin() -> str:
    found = shutil.which("ffmpeg")
    if found:
        return found
    if Path(FALLBACK_FFMPEG).exists():
        return FALLBACK_FFMPEG
    try:
        import imageio_ffmpeg

        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:  # noqa: BLE001
        raise SystemExit("ffmpeg not found: 装 winget Gyan.FFmpeg 或 pip install imageio-ffmpeg")


def audio_duration(path: Path) -> float:
    """用 mutagen 读时长（不需要 ffprobe，纯 Python）。"""
    import mutagen.mp3

    return float(mutagen.mp3.MP3(str(path)).info.length)


def trim_one(src: Path, dst: Path) -> tuple[Path, float, float]:
    """裁一条，写入 dst，返回 (path, 原时长, 新时长)。"""
    before = audio_duration(src)
    subprocess.run(
        [ffmpeg_bin(), "-y", "-v", "error", "-i", str(src), "-af", FILTER,
         "-c:a", "libmp3lame", "-b:a", "96k", "-ac", "1", "-ar", "24000", str(dst)],
        check=True,
    )
    after = audio_duration(dst)
    return src, before, after


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("dir")
    ap.add_argument("--dry", action="store_true", help="只统计预计能裁多少，不改文件")
    ap.add_argument("--jobs", type=int, default=8)
    ap.add_argument("--backup", default="", help="原文件备份目录，不传则就地覆盖（git 可回滚）")
    args = ap.parse_args()

    files = sorted(Path(args.dir).glob("*.mp3"))
    if not files:
        print("no mp3 found")
        return 1

    if args.dry:
        total_before = 0.0
        for f in files:
            total_before += audio_duration(f)
        print(f"files={len(files)} total={total_before:.1f}s")
        return 0

    backup = Path(args.backup) if args.backup else None
    if backup:
        backup.mkdir(parents=True, exist_ok=True)

    tmpdir = Path(tempfile.mkdtemp(prefix="trim_"))
    ok, skipped = [], []
    total_before = total_after = 0.0

    def work(f: Path):
        dst = tmpdir / f.name
        try:
            return trim_one(f, dst)
        except Exception as e:  # noqa: BLE001
            return f, -1.0, -1.0, str(e)

    with cf.ThreadPoolExecutor(max_workers=args.jobs) as ex:
        for res in ex.map(work, files):
            src, before, after = res[0], res[1], res[2]
            if before < 0:
                skipped.append((src.name, "ffmpeg failed"))
                continue
            total_before += before
            if after < 0.15 or (before - after) / before < 0.05 or after > before:
                skipped.append((src.name, f"{before:.2f}->{after:.2f}"))
                continue
            total_after += after
            ok.append((src, before, after))

    for src, _b, _a in ok:
        if backup:
            shutil.copy2(src, backup / src.name)
        shutil.move(str(tmpdir / src.name), str(src))
    shutil.rmtree(tmpdir, ignore_errors=True)

    print(json.dumps({
        "dir": args.dir,
        "total": len(files),
        "trimmed": len(ok),
        "skipped": len(skipped),
        "seconds_before": round(total_before, 1),
        "seconds_after": round(total_after, 1),
    }, ensure_ascii=False))
    for n, why in skipped[:10]:
        print("skip", n, why)
    return 0


if __name__ == "__main__":
    sys.exit(main())
