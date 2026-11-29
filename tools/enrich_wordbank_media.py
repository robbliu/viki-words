#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把音频 / 图片 / 音节补齐到 wordbank 各册 JSON，并把媒体文件复制到 wordbank/media/<CODE>/ 供 apkg 嵌入。

- audio_uk / audio_us：指向 wordbank/media/<CODE>/audio/{uk,us}/<slug>.mp3（源 assets/audio，96kbps 单声道）
- image：指向 wordbank/media/<CODE>/images/<word>.jpg（源 assets/base/images/<word>.webp，155 张基础库图）
- syllable：缺的从 docs/wordbank/syllable_patch.json 补（短语保持空，skipped）
"""
import glob, json, os, shutil, re
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "anki-fork/AnkiDroid/src/main/assets")
AUDIO = os.path.join(ASSETS, "audio")
IMG = os.path.join(ASSETS, "base/images")
WB = os.path.join(ROOT, "wordbank")
OUT = os.path.join(WB, "media")

def slugify(w):
    s = w.lower().strip().replace("...", "").replace("…", "")
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    return s or "item"

man = {k.lower(): v for k, v in json.load(open(os.path.join(AUDIO, "manifest.json"), encoding="utf-8"))["items"].items()}
patch = json.load(open(os.path.join(ROOT, "docs/wordbank/syllable_patch.json"), encoding="utf-8"))["items"]

stats = {"audio": 0, "noaudio": [], "img": 0, "syl": 0, "syl_empty": 0}
for f in sorted(glob.glob(os.path.join(WB, "*.json"))):
    name = os.path.basename(f)
    if name.startswith("_") or name == "schema.json":
        continue
    d = json.load(open(f, encoding="utf-8"))
    if "book" not in d:
        continue
    code = d["book"]["code"]
    mdir = os.path.join(OUT, code)
    for u in d["units"]:
        for w in u["words"]:
            word = w["word"]
            slug = slugify(word)
            # 音频
            for k in ("uk", "us"):
                src = os.path.join(AUDIO, k, slug + ".mp3")
                if os.path.exists(src):
                    rel = f"media/{code}/audio/{slug}-{k}.mp3"
                    dst = os.path.join(WB, rel)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    if not os.path.exists(dst):
                        shutil.copy2(src, dst)
                    w["audio_uk" if k == "uk" else "audio_us"] = rel
                    stats["audio"] += 1
                else:
                    stats["noaudio"].append((code, word))
            # 图片（文件名统一用 slug；短语如 "Good morning" → good_morning.webp）
            img_src = os.path.join(IMG, slug + ".webp")
            if not os.path.exists(img_src):
                img_src = os.path.join(IMG, word.lower() + ".webp")
            if os.path.exists(img_src):
                rel = f"media/{code}/images/{slug}.jpg"
                dst = os.path.join(WB, rel)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                if not os.path.exists(dst):
                    Image.open(img_src).convert("RGB").save(dst, "JPEG", quality=90, optimize=True)
                w["image"] = rel
                stats["img"] += 1
            # 音节
            if not w.get("syllable"):
                p = patch.get(word) or patch.get(word.lower())
                if p and p.get("syllable"):
                    w["syllable"] = p["syllable"]
                    w["syllable_source"] = p.get("source", "manual")
                    stats["syl"] += 1
                else:
                    stats["syl_empty"] += 1
    out = json.dumps(d, ensure_ascii=False, indent=2)
    open(f, "w", encoding="utf-8").write(out + "\n")
    print(f"{code:8s} 音={sum(1 for u in d['units'] for w in u['words'] if w.get('audio_uk'))} 图={sum(1 for u in d['units'] for w in u['words'] if w.get('image'))}")

print("音频字段写入", stats["audio"], "缺音频", len(stats["noaudio"]), stats["noaudio"][:5])
print("图片写入", stats["img"], "音节补齐", stats["syl"], "仍空（短语）", stats["syl_empty"])
