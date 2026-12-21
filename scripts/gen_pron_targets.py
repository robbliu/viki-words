"""生成跟读评分用的 target 表（单词 + 词库例句），供 APK 离线使用。

用法：C:\\Users\\robb\\viki\\pronunciada-proto\\venv\\Scripts\\python.exe scripts\\gen_pron_targets.py
输出：AnkiDroid/src/main/assets/viki-www/targets.json
"""

import json
import multiprocessing as mp
import os
import re
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LIB = os.path.join(ROOT, "AnkiDroid", "src", "main", "res", "raw", "viki_library.json")
OUT = os.path.join(ROOT, "AnkiDroid", "src", "main", "assets", "viki-www", "targets.json")


def norm(s: str) -> str:
    return re.sub(r"\s+", " ", s).strip().lower()


def work(text: str):
    from pronunciada.core import phones_for

    try:
        t = phones_for(text, "en")
        return norm(text), {"text": text, "target": t}
    except Exception as e:  # noqa: BLE001
        return norm(text), {"text": text, "error": str(e)}


def main():
    with open(LIB, encoding="utf-8") as f:
        data = json.load(f)
    texts = {}
    for e in data.get("entries", []):
        w = (e.get("w") or "").strip()
        if w:
            texts.setdefault(norm(w), w)
        for s in (e.get("st") or "").split("\n"):
            s = s.strip()
            if s:
                texts.setdefault(norm(s), s)
    items = list(texts.values())
    print("targets:", len(items), flush=True)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    out = {}
    t0 = time.time()
    workers = max(2, min(12, (os.cpu_count() or 4)))
    with mp.Pool(workers) as pool:
        for i, (key, val) in enumerate(pool.imap_unordered(work, items, chunksize=8), 1):
            out[key] = val
            if i % 200 == 0:
                print(f"{i}/{len(items)} {time.time() - t0:.0f}s", flush=True)
    errs = [k for k, v in out.items() if "error" in v]
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    print("wrote", OUT, os.path.getsize(OUT), "errors", len(errs), flush=True)
    if errs:
        print("sample errors", errs[:10], flush=True)


if __name__ == "__main__":
    sys.exit(main())