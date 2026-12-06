#!/usr/bin/env python3
"""尾音缺陷修复驱动（PC 上跑，需要 kokoro + faster-whisper）

流程（对每个词）：
  1. 用候选音色逐个合成整词 mp3（24k / 64kbps / mono）
  2. 合成完立刻 ASR 复核，只接受「完全一致」或「单复数差异」
  3. 全音色都不合格 → 不写文件，标记 rollback（保留原音）
  4. --apply 时把通过的整词覆盖进 assets；音节切片必须另行用同一音色重生成（见输出提示）

用法（PC）：
  python scripts\\fix_trailing.py --lang uk --report ..\\audit_uk_verify.csv --dry-run
  python scripts\\fix_trailing.py --lang uk --words box,cook,frog --apply

依赖：kokoro(hexgrad) / faster-whisper / ffmpeg
"""
import argparse
import csv
import json
import os
import re
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE) if os.path.basename(HERE) == "scripts" else HERE
ASSETS = os.environ.get("VIKI_AUDIO", os.path.join(REPO, "AnkiDroid/src/main/assets/audio"))
OUT = os.path.join(os.getcwd(), "trailing_fix")

# 音色候选：先被试音色，再换同语言其它音色。顺序即尝试顺序。
VOICES = {
    "uk": ["bf_emma", "bf_alice", "bf_isabella", "bf_lily"],
    "us": ["af_heart", "af_bella", "af_sarah", "af_nova"],
}
LANG_CODE = {"uk": "b", "us": "a"}

# 审计里判为「真多挂一个音节」的 A 类词（同音词/短语边界不在此列，别顺手一起修）
A_CLASS = {
    "uk": "box,cook,frog,part,hand,cap,cheap,help,peel,stop,feel,take,thank,depth,some",
    "us": "",
}


def norm(s):
    s = s.lower()
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    return " ".join(s.split())


def acceptable(word, heard):
    """完全一致 / 单复数差异 / 冠词差异 都算通过；词后多音节一律不通过"""
    w, h = norm(word.replace("_", " ")), norm(heard)
    if not h:
        return False, "empty"
    if h == w:
        return True, ""
    h2 = re.sub(r"^(a|an|the) ", "", h)
    if h2 == w:
        return True, ""
    for suf in ("s", "es", "ed", "d", "ing"):
        if h2 == w + suf or h2.rstrip("e") == w.rstrip("e") + suf:
            return True, suf
    return False, h


def synth(text, voice, lang, out_mp3, speed=1.0):
    """kokoro 合成 → wav → ffmpeg 转 24k/64k mono"""
    from kokoro import KPipeline

    pipe = KPipeline(lang_code=LANG_CODE[lang])
    chunks = []
    for _, _, audio in pipe(text, voice=voice, speed=speed):
        chunks.append(audio)
    if not chunks:
        raise RuntimeError("kokoro returned no audio")
    import numpy as np

    wav = np.concatenate([c.numpy() if hasattr(c, "numpy") else c for c in chunks])
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        import wave

        with wave.open(f.name, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(24000)
            w.writeframes((wav * 32767).astype("int16").tobytes())
        src = f.name
    subprocess.run(["ffmpeg", "-y", "-v", "quiet", "-i", src, "-ac", "1", "-ar", "24000",
                    "-b:a", "64k", out_mp3], check=True)
    os.remove(src)


def transcribe(path):
    from faster_whisper import WhisperModel

    global _M
    try:
        _M
    except NameError:
        _M = WhisperModel("base.en", device="cpu", compute_type="int8")
    out = subprocess.run(["ffmpeg", "-v", "quiet", "-i", path, "-f", "f32le",
                          "-ac", "1", "-ar", "16000", "-"], capture_output=True).stdout
    import numpy as np

    segs, _ = _M.transcribe(np.frombuffer(out, dtype=np.float32), language="en",
                            beam_size=2, vad_filter=False, condition_on_previous_text=False)
    return " ".join(s.text.strip() for s in segs).strip()


def load_words(args):
    if args.words:
        return [w.strip() for w in args.words.split(",") if w.strip()]
    if args.set == "a":
        return [w for w in A_CLASS.get(args.lang, "").split(",") if w]
    rows = list(csv.DictReader(open(args.report)))
    return [r["word"] for r in rows if r["verdict"] == "trailing"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", default="uk")
    ap.add_argument("--words", default="")
    ap.add_argument("--report", default="audit_uk_verify.csv")
    ap.add_argument("--set", choices=["a", "all"], default="a",
                    help="a=只修审计确认的真缺陷词（默认）；all=连观察项一起试")
    ap.add_argument("--apply", action="store_true", help="通过后直接覆盖 assets（默认只产出到 trailing_fix/）")
    ap.add_argument("--dry-run", action="store_true", help="只打印将要做什么")
    a = ap.parse_args()

    os.makedirs(OUT, exist_ok=True)
    words = load_words(a)
    print(f"{a.lang}: {len(words)} 个词 → {words}")
    if a.dry_run:
        for w in words:
            print(f"  [dry] {w}: 音色候选 {VOICES[a.lang]}，合成后逐条 ASR 复核")
        return

    result, ok_count = [], 0
    for w in words:
        dst = os.path.join(OUT, f"{w}.mp3")
        picked = None
        for v in VOICES[a.lang]:
            try:
                synth(w, v, a.lang, dst, speed=1.0)
            except Exception as e:
                print(f"  ! {w} / {v} 合成失败: {e}")
                continue
            heard = transcribe(dst)
            good, why = acceptable(w, heard)
            print(f"  {w:12s} {v:10s} → {heard!r} {'OK' if good else 'NG(' + str(why) + ')'}")
            if good:
                picked = (v, heard)
                break
        if picked:
            ok_count += 1
            result.append({"word": w, "voice": picked[0], "asr": picked[1], "status": "replaced"})
            if a.apply:
                subprocess.run(["cp", dst, os.path.join(ASSETS, a.lang, f"{w}.mp3")], check=True)
        else:
            result.append({"word": w, "voice": None, "asr": None, "status": "rollback"})
            print(f"  = {w} 全音色都不干净 → 保留原音")

    json.dump(result, open("trailing_fix_report.json", "w"), ensure_ascii=False, indent=2)
    print(f"\n完成：修好 {ok_count}/{len(words)}")
    changed = [r["word"] for r in result if r["status"] == "replaced"]
    if changed:
        print("\n⚠ 音节切片必须用同一音色重生成，否则一个词内部音色跳变：")
        for r in result:
            if r["status"] == "replaced":
                print(f"  {r['word']}: 用 {r['voice']} 重跑切片（bcz\\kk_gen.py / sylmap），再跑 audit_syl.py")
    print("\n下一步：")
    print("  1) python scripts/audit_asr.py --lang %s   # 确认 trailing 归零" % a.lang)
    print("  2) python bcz/audit_syl.py                 # 切分断言 + 黄金回归")
    print("  3) 提交 mp3 + manifest，出包")


if __name__ == "__main__":
    main()
