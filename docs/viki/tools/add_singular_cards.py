#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""给一上/一下/二下补「单数原形」独立卡（配图 + 英音/美音 + 手写小学级例句）。

用法：
  python add_singular_cards.py --steps wordbank,image,audio,library
  分步执行，可重复跑（已存在的内容会跳过）。
"""
from __future__ import annotations

import argparse
import asyncio
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]          # docs/viki
ASSETS_IMG = ROOT.parents[1] / "AnkiDroid/src/main/assets/base/images"
LIB = ROOT.parents[1] / "AnkiDroid/src/main/res/raw/viki_library.json"
TMP = Path(os.environ.get("TEMP", "/tmp")) / "viki_singular_tts"

VOICES = {"us": "en-US-AriaNeural", "uk": "en-GB-SoniaNeural"}
RATE = "-15%"


def spec(word, ipa, cn, ex_en, ex_cn, syl, coll, conf):
    return dict(word=word, ipa=ipa, cn=cn, ex_en=ex_en, ex_cn=ex_cn,
                syl=syl, coll=coll, conf=conf)


NEW = {
    "BJ-1A": [
        ("boys", spec("boy", "/bɔɪ/", "男孩",
            "The boy is my brother.\nThe boy is running.\nThat boy is tall.",
            "这个男孩是我哥哥。\n这个男孩在跑步。\n那个男孩很高。",
            "boy", "a good boy::一个好男孩\nboys and girls::男孩和女孩",
            "boys::复数，两个以上男孩")),
        ("girls", spec("girl", "/ɡɜːl/", "女孩",
            "The girl is my sister.\nThe girl is singing.\nThat girl is happy.",
            "这个女孩是我妹妹。\n这个女孩在唱歌。\n那个女孩很开心。",
            "girl", "a little girl::一个小女孩\ntwo girls::两个女孩",
            "boys::男孩（girl 是女的）\nbird::鸟（读音有点像）")),
        ("ears", spec("ear", "/ɪə(r)/", "耳朵",
            "Touch your ear.\nMy ear is small.\nI hear with my ear.",
            "摸摸你的耳朵。\n我的耳朵很小。\n我用耳朵听。",
            "ear", "two ears::两只耳朵\na rabbit's ear::兔子的耳朵",
            "hear::听见（读音一样）")),
        ("eyes", spec("eye", "/aɪ/", "眼睛",
            "My eye is big.\nClose one eye.\nI see with my eye.",
            "我的一只眼睛很大。\n闭上一只眼睛。\n我用眼睛看。",
            "eye", "big eyes::大眼睛\nclose your eyes::闭上眼睛",
            "ears::耳朵（别混）\nI::我（读音一样）")),
    ],
    "BJ-1B": [
        ("apples", spec("apple", "/ˈæpl/", "苹果",
            "I have an apple.\nThe apple is red.\nThis apple is sweet.",
            "我有一个苹果。\n这个苹果是红色的。\n这个苹果很甜。",
            "ap-ple", "a red apple::一个红苹果\nan apple a day::每天一个苹果",
            "apples::复数，好几个苹果")),
        ("bananas", spec("banana", "/bəˈnɑːnə/", "香蕉",
            "I eat a banana.\nThe banana is yellow.\nThis banana is sweet.",
            "我吃一根香蕉。\n这根香蕉是黄色的。\n这根香蕉很甜。",
            "ba-nana", "a yellow banana::一根黄香蕉\ntwo bananas::两根香蕉",
            "oranges::橙子（颜色像，别混）")),
        ("eggs", spec("egg", "/eɡ/", "蛋，鸡蛋",
            "I have an egg.\nThe egg is white.\nI eat an egg for breakfast.",
            "我有一个鸡蛋。\n这个鸡蛋是白色的。\n我早饭吃一个鸡蛋。",
            "egg", "two eggs::两个鸡蛋\na boiled egg::一个煮鸡蛋",
            "leg::腿（读音接近）")),
        ("grapes", spec("grape", "/ɡreɪp/", "葡萄",
            "This grape is sweet.\nI eat one grape.\nThe grape is purple.",
            "这颗葡萄很甜。\n我吃了一颗葡萄。\n这颗葡萄是紫色的。",
            "grape", "a purple grape::一颗紫葡萄\ngrapes are sweet::葡萄很甜",
            "group::小组（读音像）")),
        ("noodles", spec("noodle", "/ˈnuːdl/", "面条（常用复数 noodles）",
            "This noodle is long.\nI like noodles.\nMum cooks noodles for me.",
            "这根面条很长。\n我喜欢吃面条。\n妈妈给我做面条。",
            "noo-dle", "a bowl of noodles::一碗面条\ntwo noodles::两根面条",
            "noodles::复数，常说 a bowl of noodles")),
        ("pears", spec("pear", "/peə(r)/", "梨",
            "This pear is sweet.\nI eat a pear.\nThe pear is green.",
            "这个梨很甜。\n我吃一个梨。\n这个梨是绿色的。",
            "pear", "a sweet pear::一个甜梨\ntwo pears::两个梨",
            "bear::熊（读音像）")),
    ],
    "BJ-2B": [
        ("trees", spec("tree", "/triː/", "树",
            "The tree is tall.\nI see a big tree.\nBirds sing in the tree.",
            "这棵树很高。\n我看见一棵大树。\n鸟儿在树上唱歌。",
            "tree", "a tall tree::一棵高高的树\nin the tree::在树上",
            "three::三（读音像）")),
        ("flowers", spec("flower", "/ˈflaʊə(r)/", "花",
            "The flower is red.\nI pick a flower for Mum.\nThis flower is beautiful.",
            "这朵花是红色的。\n我给妈妈摘一朵花。\n这朵花很好看。",
            "flower", "a red flower::一朵红花\nwater the flowers::浇花",
            "floor::地板（读音像）")),
    ],
}


def slug(word: str) -> str:
    return word.lower().replace(" ", "_")


def step_wordbank() -> list[tuple[str, str]]:
    """把单数卡插到复数卡前面，返回 (book, word) 清单。"""
    added: list[tuple[str, str]] = []
    for code, items in NEW.items():
        p = ROOT / "wordbank" / f"{code}.json"
        data = json.loads(p.read_text(encoding="utf-8"))
        for before_word, sp in items:
            done = False
            for u in data["units"]:
                names = [w["word"].lower() for w in u["words"]]
                if before_word.lower() not in names:
                    continue
                if any(w["word"].lower() == sp["word"].lower() for w in u["words"]):
                    done = True
                    break
                ref = u["words"][names.index(before_word.lower())]
                entry = {
                    "id": f"{code}-u{ref['unit']}-{slug(sp['word'])}",
                    "word": sp["word"],
                    "ipa": sp["ipa"],
                    "ipa_us": sp["ipa"],
                    "pos": "n.",
                    "cn": [sp["cn"]],
                    "example_en": sp["ex_en"],
                    "example_cn": sp["ex_cn"],
                    "syllable": sp["syl"],
                    "unit": ref["unit"],
                    "ipa_source": "manual",
                    "source": "yyld",
                    "example_source": "manual",
                    "tags": list(ref["tags"]),
                    "audio_uk": f"media/{code}/audio/{slug(sp['word'])}-uk.mp3",
                    "audio_us": f"media/{code}/audio/{slug(sp['word'])}-us.mp3",
                    "image": f"media/{code}/images/{slug(sp['word'])}.jpg",
                    "collocation": sp["coll"],
                    "confusable": sp["conf"],
                }
                u["words"].insert(names.index(before_word.lower()), entry)
                done = True
                break
            if done:
                added.append((code, sp["word"]))
            else:
                print(f"[skip] {code} {sp['word']} 未找到锚点或已存在")
        p.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
        total = sum(len(u["words"]) for u in data["units"])
        print(f"{code}: 词数 {total}")
    return added


def step_image() -> None:
    from PIL import Image
    for code, items in NEW.items():
        outdir = ROOT / "wordbank" / "media" / code / "images"
        outdir.mkdir(parents=True, exist_ok=True)
        for _, sp in items:
            w = slug(sp["word"])
            dst = outdir / f"{w}.jpg"
            if dst.exists():
                print(f"[img skip] {dst.name}")
                continue
            src = ASSETS_IMG / f"{w}.webp"
            if not src.exists():
                print(f"[img miss] {w} 无图，留空")
                continue
            im = Image.open(src).convert("RGB")
            im.save(dst, quality=88, optimize=True)
            print(f"[img] {dst}  {dst.stat().st_size // 1024} KB")


def step_audio() -> None:
    import edge_tts

    TMP.mkdir(parents=True, exist_ok=True)
    jobs = [(c, sp["word"]) for c, items in NEW.items() for _, sp in items]

    async def one(code: str, word: str, acc: str) -> None:
        dst = ROOT / "wordbank" / "media" / code / "audio" / f"{slug(word)}-{acc}.mp3"
        if dst.exists():
            print(f"[audio skip] {dst.name}")
            return
        raw = TMP / f"{code}_{slug(word)}_{acc}.mp3"
        for attempt in range(3):
            try:
                await edge_tts.Communicate(word, VOICES[acc], rate=RATE).save(str(raw))
                break
            except Exception as e:  # noqa: BLE001
                if attempt == 2:
                    print(f"[audio FAIL] {word} {acc}: {e}")
                    return
        # 直接就是 mp3；用 pydub/ffmpeg 不可用，保持 24k/48k 原采样，体积影响很小
        raw.replace(dst)
        print(f"[audio] {dst.name}  {dst.stat().st_size // 1024} KB")

    async def main() -> None:
        sem = asyncio.Semaphore(3)

        async def guarded(c, w, a):
            async with sem:
                await one(c, w, a)

        await asyncio.gather(*[guarded(c, w, a) for c, w in jobs for a in ("uk", "us")])

    asyncio.run(main())


def step_library() -> None:
    """以 wordbank 为准重写这几册在索引里的 entries 与 total。"""
    lib = json.loads(LIB.read_text(encoding="utf-8"))
    entries = lib["entries"]
    for code in NEW:
        wb = json.loads((ROOT / "wordbank" / f"{code}.json").read_text(encoding="utf-8"))
        words = [w for u in wb["units"] for w in u["words"]]
        book = next(b for b in lib["books"] if b["code"] == code)
        idx: list[int] = []
        for w in words:
            entries.append({
                "w": w.get("word", ""),
                "ipa": w.get("ipa", ""),
                "cn": "\n".join(w.get("cn") or []),
                "en": "",
                "st": w.get("example_en", ""),
                "sc": w.get("example_cn", ""),
                "syl": w.get("syllable", ""),
                "img": Path(w["image"]).name if w.get("image") else "",
                "fo": "",
                "co": w.get("collocation", ""),
                "cf": w.get("confusable", ""),
            })
            idx.append(len(entries) - 1)
        book["entries"] = idx
        book["total"] = len(words)
        print(f"{code}: total -> {len(words)}")
    LIB.write_text(json.dumps(lib, ensure_ascii=False), encoding="utf-8")
    print(f"索引已写回：entries {len(entries)}")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--steps", default="wordbank,image,audio,library")
    args = ap.parse_args()
    steps = [s.strip() for s in args.steps.split(",") if s.strip()]
    if "wordbank" in steps:
        step_wordbank()
    if "image" in steps:
        step_image()
    if "audio" in steps:
        step_audio()
    if "library" in steps:
        step_library()
    return 0


if __name__ == "__main__":
    sys.exit(main())
