#!/usr/bin/env python3
"""全库单词音频 ASR 审计：把每条整词 mp3 用 whisper 听写，与文件名比对，找出
「词尾多增生音节」这类音频缺陷。

用法：
  python3 audit_asr.py --lang uk [--limit 20] [--workers 6] [--model base.en]

输出：
  audit_<lang>.jsonl   逐条结果（可断点续跑，已完成的会跳过）
  audit_<lang>.csv     汇总表（word,asr,verdict,dur）
verdict:
  exact      完全一致
  inflection 单复数/时态差异（可接受）
  trailing   ASR 听到词后多出音节（重点：疑似同 club→"Cluby" 缺陷）
  other      其它不一致（口音/连读/ASR 误听，需人工抽查）
"""
import argparse, csv, json, os, re, sys, glob, time
from multiprocessing import Pool

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE) if os.path.basename(HERE) == "scripts" else HERE
ROOT = os.environ.get("VIKI_AUDIO", os.path.join(REPO, "AnkiDroid/src/main/assets/audio"))
OUT_DIR = os.environ.get("VIKI_AUDIT_OUT", os.getcwd())

def norm(s):
    s = s.lower()
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    return " ".join(s.split())

def verdict(word, asr):
    w = norm(word.replace("_", " "))
    a = norm(asr)
    if not a:
        return "other", "empty"
    if a == w:
        return "exact", ""
    # 去掉标点后可能带冠词
    a2 = re.sub(r"^(a|an|the) ", "", a)
    if a2 == w:
        return "exact", ""
    # 单复数/时态
    for suf in ("s", "es", "ed", "d", "ing"):
        if a2 == w + suf or a2.rstrip("e") == w.rstrip("e") + suf:
            return "inflection", suf
    # 词后多音节（含空格分隔的多 token，或单词内多音节）
    if a2.startswith(w + " "):
        return "trailing", a2[len(w):].strip()
    if a2.startswith(w) and len(a2) > len(w):
        tail = a2[len(w):]
        if tail in ("s", "es", "d", "ed"):
            return "inflection", tail
        return "trailing", tail
    return "other", ""

_MODEL = None
def _init(model_name):
    global _MODEL
    from faster_whisper import WhisperModel
    os.environ.setdefault("HF_ENDPOINT", "https://hf-mirror.com")
    _MODEL = WhisperModel(model_name, device="cpu", compute_type="int8", cpu_threads=1)

def decode(path):
    """用 ffmpeg 解码成 16k 单声道 float32，绕开 PyAV 版本差异。"""
    import subprocess, numpy as np
    p = subprocess.run(["ffmpeg", "-v", "quiet", "-i", path, "-f", "f32le",
                        "-ac", "1", "-ar", "16000", "-"], capture_output=True)
    return np.frombuffer(p.stdout, dtype=np.float32)

def _work(path):
    word = os.path.basename(path)[:-4]
    try:
        audio = decode(path)
        segs, info = _MODEL.transcribe(audio, language="en", beam_size=1,
                                      vad_filter=False, condition_on_previous_text=False)
        text = " ".join(s.text.strip() for s in segs).strip()
        dur = round(len(audio) / 16000, 3)
    except Exception as e:
        return {"word": word, "asr": "", "verdict": "error", "tail": str(e), "dur": 0}
    v, tail = verdict(word, text)
    return {"word": word, "asr": text, "verdict": v, "tail": tail, "dur": dur}

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", default="uk")
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--workers", type=int, default=6)
    ap.add_argument("--model", default="base.en")
    ap.add_argument("--shuffle", action="store_true")
    a = ap.parse_args()

    files = sorted(glob.glob(f"{ROOT}/{a.lang}/*.mp3"))
    jsonl = f"{OUT_DIR}/audit_{a.lang}.jsonl"
    done = set()
    if os.path.exists(jsonl):
        with open(jsonl) as f:
            for line in f:
                try: done.add(json.loads(line)["word"])
                except: pass
    todo = [p for p in files if os.path.basename(p)[:-4] not in done]
    if a.shuffle:
        import random; random.seed(7); random.shuffle(todo)
    if a.limit:
        todo = todo[:a.limit]
    print(f"{a.lang}: total {len(files)}, done {len(done)}, todo {len(todo)}", flush=True)

    t0 = time.time()
    with Pool(a.workers, initializer=_init, initargs=(a.model,)) as pool, open(jsonl, "a") as out:
        for i, r in enumerate(pool.imap_unordered(_work, todo, chunksize=8), 1):
            out.write(json.dumps(r, ensure_ascii=False) + "\n")
            out.flush()
            if i % 50 == 0:
                el = time.time() - t0
                print(f"  {i}/{len(todo)}  {i/el*60:.0f}/min  eta {(len(todo)-i)/(i/el)/60:.1f}min", flush=True)

    rows = [json.loads(l) for l in open(jsonl)]
    seen = {}
    for r in rows: seen[r["word"]] = r
    rows = list(seen.values())
    with open(f"{OUT_DIR}/audit_{a.lang}.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["word", "verdict", "asr", "tail", "dur"])
        w.writeheader()
        for r in sorted(rows, key=lambda x: (x["verdict"], x["word"])):
            w.writerow({k: r.get(k, "") for k in w.fieldnames})
    from collections import Counter
    c = Counter(r["verdict"] for r in rows)
    print("done", dict(c), f"{time.time()-t0:.0f}s")

if __name__ == "__main__":
    main()
