#!/usr/bin/env python3
"""补齐词库中尚无音频的词条（与 build_audio.py 同参数：en-US-AriaNeural / en-GB-SoniaNeural, rate=-15%, mp3 96k 单声道）。"""
import asyncio, json, os, re, glob, subprocess, time, edge_tts

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "anki-fork/AnkiDroid/src/main/assets/audio")
TMP = "/tmp/viki_tts"
VOICES = {"us": "en-US-AriaNeural", "uk": "en-GB-SoniaNeural"}
RATE = "-15%"

def slugify(w):
    s = w.lower().strip().replace("...", "").replace("…", "")
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    return s or "item"

def collect_words():
    words = []
    for f in sorted(glob.glob(os.path.join(ROOT, "wordbank/*.json"))):
        if os.path.basename(f).startswith("_"):
            continue
        d = json.load(open(f, encoding="utf-8"))
        if "book" not in d:
            continue
        for u in d["units"]:
            for w in u["words"]:
                words.append(w["word"])
    return words

def to_mp3(src, dst):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-b:a", "96k", "-ac", "1", dst], check=True)

async def main():
    all_words = collect_words()
    man = json.load(open(os.path.join(ASSETS, "manifest.json"), encoding="utf-8"))
    known = {k.lower() for k in man["items"]}
    todo = sorted({w for w in all_words if w.lower() not in known})
    print(f"词条 {len(all_words)}  待补音频 {len(todo)}")
    os.makedirs(TMP, exist_ok=True)
    sem = asyncio.Semaphore(3)
    ok = fail = skip = 0
    async def one(word):
        nonlocal ok, fail, skip
        async with sem:
            s = slugify(word)
            for k, voice in VOICES.items():
                dst = os.path.join(ASSETS, k, s + ".mp3")
                if os.path.exists(dst) and os.path.getsize(dst) > 2000:
                    skip += 1
                    continue
                for attempt in range(1, 4):
                    try:
                        tmp = os.path.join(TMP, f"{s}_{k}.mp3")
                        await edge_tts.Communicate(word, voice, rate=RATE).save(tmp)
                        to_mp3(tmp, dst)
                        os.remove(tmp)
                        ok += 1
                        break
                    except Exception as e:
                        if attempt == 3:
                            print("FAIL", word, k, e)
                            fail += 1
                        else:
                            await asyncio.sleep(2 * attempt)
    t0 = time.time()
    await asyncio.gather(*[one(w) for w in todo])
    for w in todo:
        s = slugify(w)
        man["items"][w] = {
            "slug": s,
            "us": f"audio/us/{s}.mp3" if os.path.exists(os.path.join(ASSETS, "us", s + ".mp3")) else "",
            "uk": f"audio/uk/{s}.mp3" if os.path.exists(os.path.join(ASSETS, "uk", s + ".mp3")) else "",
        }
    man["generated"] = time.strftime("%Y-%m-%d")
    json.dump(man, open(os.path.join(ASSETS, "manifest.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    print(f"done ok={ok} skip={skip} fail={fail} in {int(time.time()-t0)}s  manifest={len(man['items'])}")

asyncio.run(main())
