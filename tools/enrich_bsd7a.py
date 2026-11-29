#!/usr/bin/env python3
"""Viki Words · 北师大七上（BSD-7A）内容补全与音频生成

用途：
  1. 把 wordbank/dict/uN.json 里的 ipa/pos/cn/example 合并进 wordbank/BSD-7A.json
  2. 用本地 Piper TTS（离线、无版权问题）给每个词生成英音/美音 mp3
  3. 输出可直接喂给 tools/build_apkg.py 的 JSON

依赖：
  pip install piper-tts
  两个音色文件放在 voice/ 下：en_GB-alan-medium.onnx、en_US-amy-medium.onnx
  ffmpeg（合成 wav → 22.05k 单声道 48kbps mp3，压到每条约 3–6KB）

用法：
  python3 tools/enrich_bsd7a.py
  python3 tools/enrich_bsd7a.py --no-audio   # 只合并文本，不生成音频
"""
from __future__ import annotations

import argparse
import io
import json
import re
import subprocess
import wave
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WB = ROOT / "wordbank"
VOICE = ROOT / "voice"
MEDIA = WB / "media" / "BSD-7A" / "audio"


def slug(word: str) -> str:
    return re.sub(r"[^a-z0-9]+", "-", word.lower()).strip("-")


def load_dict() -> dict[str, dict]:
    merged: dict[str, dict] = {}
    for path in sorted((WB / "dict").glob("u*.json")):
        merged.update(json.loads(path.read_text(encoding="utf-8")))
    return merged


def synth_one(job: tuple[str, str, str, str]) -> tuple[str, str]:
    """job = (voice_onnx, text, out_path, tmp_wav)"""
    from piper import PiperVoice

    onnx, text, out_path, tmp_wav = job
    voice = PiperVoice.load(onnx)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        voice.synthesize_wav(text, wf)
    Path(tmp_wav).write_bytes(buf.getvalue())
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-i", tmp_wav,
         "-ac", "1", "-ar", "22050", "-b:a", "48k", out_path],
        check=True,
    )
    Path(tmp_wav).unlink(missing_ok=True)
    return out_path, text


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--book", default="BSD-7A")
    ap.add_argument("--no-audio", action="store_true")
    args = ap.parse_args()

    book_path = WB / f"{args.book}.json"
    data = json.loads(book_path.read_text(encoding="utf-8"))
    extra = load_dict()

    jobs: list[tuple[str, str, str, str]] = []
    missing: list[str] = []
    for unit in data["units"]:
        for w in unit["words"]:
            word = w["word"]
            info = extra.get(word)
            if not info:
                missing.append(word)
                continue
            w["ipa"] = info.get("ipa", "")
            w["pos"] = info.get("pos", "")
            w["cn"] = info.get("cn", [])
            w["example_en"] = info.get("en", "")
            w["example_cn"] = info.get("cn_s", "")
            w["syllable"] = ""
            base = slug(word)
            if not args.no_audio:
                rel_uk = f"media/BSD-7A/audio/uk/{base}.mp3"
                rel_us = f"media/BSD-7A/audio/us/{base}.mp3"
                w["audio_uk"] = rel_uk
                w["audio_us"] = rel_us
                temp = f"/tmp/tts-{base}"
                jobs.append((str(VOICE / "en_GB-alan-medium.onnx"), word, str(WB / rel_uk), temp + "-uk.wav"))
                jobs.append((str(VOICE / "en_US-amy-medium.onnx"), word, str(WB / rel_us), temp + "-us.wav"))

    if missing:
        print(f"[warn] {len(missing)} 个词没有释义数据：{missing[:10]}")

    if jobs:
        (MEDIA / "uk").mkdir(parents=True, exist_ok=True)
        (MEDIA / "us").mkdir(parents=True, exist_ok=True)
        done = 0
        with ProcessPoolExecutor(max_workers=4) as pool:
            for _ in pool.map(synth_one, jobs):
                done += 1
                if done % 50 == 0:
                    print(f"  音频 {done}/{len(jobs)}")

    book_path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    total = sum(len(u["words"]) for u in data["units"])
    print(f"{args.book}: {total} 词已合并，音频 {len(jobs)} 条 -> {MEDIA}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
