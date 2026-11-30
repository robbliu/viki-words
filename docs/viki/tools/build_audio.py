#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""批量生成单词音频（美音 en-US-AriaNeural / 英音 en-GB-SoniaNeural）。

- 语速 -15%（比正常略慢，适合低年级跟读/听写）
- 输出 mp3 96kbps 单声道，落点 assets/audio/{us,uk}/<slug>.mp3
- 断点续传：已存在的文件跳过；失败重试 3 次
- 产出 assets/audio/manifest.json：word -> {slug, us, uk}
"""

import asyncio
import json
import os
import re
import subprocess
import sys
import time

import edge_tts

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "anki-fork/AnkiDroid/src/main/assets/audio")
TMP = "/tmp/viki_tts"
VOICES = {"us": "en-US-AriaNeural", "uk": "en-GB-SoniaNeural"}
RATE = "-15%"
CONCURRENCY = 3
RETRY = 3
LOG = os.path.join(ROOT, "docs/audio_progress.log")


def slugify(w: str) -> str:
    s = w.lower().strip()
    s = s.replace("...", "").replace("…", "")
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    return s or "item"


def log(msg: str) -> None:
    line = f"[{time.strftime('%H:%M:%S')}] {msg}"
    print(line, flush=True)
    with open(LOG, "a", encoding="utf-8") as f:
        f.write(line + "\n")


def to_mp3(src: str, dst: str) -> None:
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-b:a", "96k", "-ac", "1", dst],
        check=True,
    )


async def synth(word: str, slug: str, sem: asyncio.Semaphore, stats: dict) -> None:
    async with sem:
        for voice_key, voice in VOICES.items():
            dst = os.path.join(ASSETS, voice_key, f"{slug}.mp3")
            if os.path.exists(dst) and os.path.getsize(dst) > 2000:
                stats["skip"] += 1
                continue
            for attempt in range(1, RETRY + 1):
                try:
                    tmp = os.path.join(TMP, f"{slug}_{voice_key}.mp3")
                    comm = edge_tts.Communicate(word, voice, rate=RATE)
                    await comm.save(tmp)
                    to_mp3(tmp, dst)
                    os.remove(tmp)
                    stats["ok"] += 1
                    break
                except Exception as e:  # noqa: BLE001
                    if attempt == RETRY:
                        stats["fail"].append(f"{voice_key}:{word}:{e}")
                        log(f"FAIL {voice_key} {word} {e}")
                    else:
                        await asyncio.sleep(2 * attempt)


async def main() -> None:
    words = json.load(open("/tmp/audio_words.json", encoding="utf-8"))
    for k in VOICES:
        os.makedirs(os.path.join(ASSETS, k), exist_ok=True)
    os.makedirs(TMP, exist_ok=True)
    os.makedirs(os.path.dirname(LOG), exist_ok=True)

    stats = {"ok": 0, "skip": 0, "fail": []}
    sem = asyncio.Semaphore(CONCURRENCY)
    t0 = time.time()
    log(f"start words={len(words)} voices={len(VOICES)} total={len(words)*len(VOICES)}")
    tasks = [synth(w, slugify(w), sem, stats) for w in words]
    done = 0
    for coro in asyncio.as_completed(tasks):
        await coro
        done += 1
        if done % 50 == 0:
            log(f"progress {done}/{len(tasks)} ok={stats['ok']} skip={stats['skip']} fail={len(stats['fail'])} {int(time.time()-t0)}s")

    manifest = {}
    for w in words:
        s = slugify(w)
        manifest[w] = {
            "slug": s,
            "us": f"audio/us/{s}.mp3" if os.path.exists(os.path.join(ASSETS, "us", s + ".mp3")) else "",
            "uk": f"audio/uk/{s}.mp3" if os.path.exists(os.path.join(ASSETS, "uk", s + ".mp3")) else "",
        }
    with open(os.path.join(ASSETS, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump({"generated": time.strftime("%Y-%m-%d"), "rate": RATE, "voices": VOICES, "items": manifest}, f, ensure_ascii=False, indent=2)
    log(f"done ok={stats['ok']} skip={stats['skip']} fail={len(stats['fail'])} in {int(time.time()-t0)}s")
    if stats["fail"]:
        log("fail sample: " + " | ".join(stats["fail"][:10]))


if __name__ == "__main__":
    asyncio.run(main())
