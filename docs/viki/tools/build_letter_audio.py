#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 26 个字母「念名」音频（拼写键盘用）。

- 与单词音频同源音色：en-US-AriaNeural（美音），语速 -10%
- 落点 assets/audio/letters/<a-z>.mp3
- 文本用「读音拼写」（ay / bee / see …），因为 TTS 直接读单个字母 A 会当成冠词

用法：python docs/viki/tools/build_letter_audio.py
"""

import asyncio
import os
from pathlib import Path

import edge_tts

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "AnkiDroid" / "src" / "main" / "assets" / "audio" / "letters"
VOICE = "en-US-AriaNeural"
RATE = "-10%"

# 字母 -> 念名的读音拼写（美式）
SPELL = {
    "a": "ay",
    "b": "bee",
    "c": "see",
    "d": "dee",
    "e": "ee",
    "f": "eff",
    "g": "gee",
    "h": "aitch",
    "i": "eye",
    "j": "jay",
    "k": "kay",
    "l": "ell",
    "m": "em",
    "n": "en",
    "o": "oh",
    "p": "pee",
    "q": "cue",
    "r": "ar",
    "s": "ess",
    "t": "tee",
    "u": "you",
    "v": "vee",
    "w": "double you",
    "x": "ex",
    "y": "why",
    "z": "zee",
}


async def one(letter: str, text: str) -> None:
    dst = OUT / f"{letter}.mp3"
    comm = edge_tts.Communicate(text, VOICE, rate=RATE)
    await comm.save(str(dst))
    print(f"{letter}: '{text}' -> {dst.stat().st_size} bytes")


async def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for letter in sorted(SPELL):
        await one(letter, SPELL[letter])


if __name__ == "__main__":
    asyncio.run(main())
