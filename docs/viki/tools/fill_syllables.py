#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""补音节：扫描全库 apkg，给缺 Syllable 字段的词条生成音节补丁。

规则：
- 单词：pyphen(en_GB) 切分 + 人工表修正（短词/复合词 pyphen 不切）。
- 短语（含空格）：不切音节，标 skip（短语用整句朗读更自然，不做音节拆分）。
输出 docs/wordbank/syllable_patch.json：{word: {syllable, source, books[]}} + skipped 列表。
"""

import glob
import json
import os
import sqlite3
import tempfile
import zipfile

import pyphen

DIC = pyphen.Pyphen(lang="en_GB")

MANUAL = {
    "body": "bo-dy", "grandpa": "grand-pa", "grandma": "grand-ma", "grandparent": "grand-par-ent",
    "uncle": "un-cle", "baby": "ba-by", "purple": "pur-ple", "twenty": "twen-ty",
    "panda": "pan-da", "apple": "ap-ple", "classroom": "class-room", "eraser": "e-ras-er",
    "ruler": "ru-ler", "open": "o-pen", "today": "to-day", "monday": "Mon-day",
    "thursday": "Thurs-day", "sunday": "Sun-day", "cinema": "ci-ne-ma", "taxi": "ta-xi",
    "husband": "hus-band", "biology": "bi-ol-ogy", "geography": "ge-og-ra-phy",
    "technology": "tech-no-lo-gy", "volunteer": "vol-un-teer", "satellite": "sat-el-lite",
    "navigation": "nav-i-ga-tion", "education": "ed-u-ca-tion", "museum": "mu-se-um",
    "national": "na-tion-al", "republic": "re-pub-lic", "university": "u-ni-ver-si-ty",
    "restaurant": "res-tau-rant", "vegetable": "veg-e-ta-ble", "comfortable": "com-fort-a-ble",
    "interesting": "in-ter-est-ing", "different": "dif-fer-ent", "favourite": "fau-vou-rite",
    "camera": "cam-er-a", "banana": "ba-nan-a", "tomato": "to-ma-to", "potato": "po-ta-to",
    # pyphen 对双音节短词不切（每侧至少 2 字母规则），人工补
    "caring": "car-ing", "noisy": "noi-sy", "really": "re-al-ly", "hobby": "hob-by",
    "pretty": "pret-ty", "funny": "fun-ny", "bottle": "bot-tle", "everything": "ev-ery-thing",
    "ready": "read-y", "carry": "car-ry", "shower": "show-er", "either": "ei-ther",
    "messy": "mess-y", "around": "a-round", "friendly": "friend-ly", "forest": "for-est",
    "along": "a-long", "crazy": "cra-zy", "writer": "writ-er", "artist": "art-ist",
    "olympic": "O-lym-pic", "nature": "na-ture", "drama": "dra-ma", "dragon": "dra-gon",
    "afraid": "a-fraid", "africa": "Af-ri-ca", "brazil": "Bra-zil", "canada": "Can-a-da",
    "china": "Chi-na", "italy": "I-tal-y", "kenya": "Ken-ya", "malawi": "Ma-la-wi",
}


def syllabify(word: str) -> tuple[str, str]:
    key = word.lower()
    if key in MANUAL:
        return MANUAL[key], "manual"
    if len(word) < 3 or " " in word or "'" in word:
        return word, "machine"
    return DIC.inserted(key).replace("·", "-"), "machine"


def main() -> None:
    rows = []
    for p in sorted(glob.glob("dist/VikiWords-*.apkg")):
        z = zipfile.ZipFile(p)
        d = tempfile.mkdtemp()
        z.extract("collection.anki2", d)
        c = sqlite3.connect(os.path.join(d, "collection.anki2"))
        rows = c.execute("select flds from notes").fetchall()
        break

    patch, skipped = {}, []
    for (f,) in rows:
        a = f.split("\x1f")

        def g(i, a=a):
            return a[i].strip() if len(a) > i else ""

        if g(9):
            continue
        word, book = g(0), g(10)
        if not word:
            continue
        if " " in word:
            skipped.append({"word": word, "book": book, "reason": "短语不切音节"})
            continue
        syl, src = syllabify(word)
        rec = patch.setdefault(word, {"syllable": syl, "source": src, "books": []})
        if book and book not in rec["books"]:
            rec["books"].append(book)

    out = {
        "schema_version": "1.0",
        "kind": "syllable_patch",
        "generated": "2026-11-29",
        "note": "补齐缺少 Syllable 字段的词条；短语不切分",
        "count": len(patch),
        "skipped_count": len(skipped),
        "items": patch,
        "skipped": skipped,
    }
    path = "docs/wordbank/syllable_patch.json"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
        f.write("\n")
    man = sum(1 for v in patch.values() if v["source"] == "manual")
    print(f"written {path} words={len(patch)} manual={man} machine={len(patch)-man} skipped={len(skipped)}")


if __name__ == "__main__":
    main()
