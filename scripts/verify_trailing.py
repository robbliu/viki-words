#!/usr/bin/env python3
"""对 audit_<lang>.jsonl 里 verdict=trailing 的候选做二次复判（更大模型），避免 base.en 的误听被当成缺陷。
用法：VIKI_AUDIO=... python3 verify_trailing.py --lang uk --model small.en
输出：audit_<lang>_verify.csv（word, base_asr, small_asr, confirmed）
"""
import argparse, csv, json, os, glob, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_asr import decode, verdict  # 复用解码与判定
from faster_whisper import WhisperModel

ap = argparse.ArgumentParser()
ap.add_argument("--lang", default="uk")
ap.add_argument("--model", default="small.en")
ap.add_argument("--in", dest="inp", default="")
a = ap.parse_args()

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE) if os.path.basename(HERE) == "scripts" else HERE
ROOT = os.environ.get("VIKI_AUDIO", os.path.join(REPO, "AnkiDroid/src/main/assets/audio"))
rows = [json.loads(l) for l in open(a.inp or f"audit_{a.lang}.jsonl")]
cands = [r for r in rows if r["verdict"] == "trailing"]
print(f"{a.lang}: trailing 候选 {len(cands)}")

m = WhisperModel(a.model, device="cpu", compute_type="int8", cpu_threads=2)
out = []
for i, r in enumerate(cands, 1):
    p = f"{ROOT}/{a.lang}/{r['word']}.mp3"
    segs, _ = m.transcribe(decode(p), language="en", beam_size=2, vad_filter=False,
                           condition_on_previous_text=False)
    text = " ".join(s.text.strip() for s in segs).strip()
    v, tail = verdict(r["word"], text)
    out.append({"word": r["word"], "base_asr": r["asr"], "asr": text,
                "verdict": v, "tail": tail, "dur": r.get("dur", "")})
    print(f"  {i}/{len(cands)} {r['word']}: base={r['asr']!r} small={text!r} -> {v}", flush=True)

with open(f"audit_{a.lang}_verify.csv", "w", newline="") as f:
    w = csv.DictWriter(f, fieldnames=["word", "verdict", "tail", "asr", "base_asr", "dur"])
    w.writeheader()
    for r in out:
        w.writerow({k: r.get(k, "") for k in w.fieldnames})
c = sum(1 for r in out if r["verdict"] == "trailing")
print(f"复判后仍 trailing: {c}/{len(out)}")
