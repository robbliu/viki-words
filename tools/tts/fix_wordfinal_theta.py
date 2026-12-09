#!/usr/bin/env python3
"""词尾 /θ/ 太轻的修复：重新合成 + 摩擦尾段平滑增益。

背景（2026-12-10）：af_heart 对「词尾 /θ/」普遍压得很低。全库扫 46 个 -th 结尾的美音词，
θ 相对元音峰值的中位约 -25dB，但 south / mouth / earth / with / north / health / both 等
17 条低到 -31 ~ -41dB，真机上听着「th 没了」（用户报 south）。
词末 /s/ 在同库约 -10dB，本脚本把 θ 抬到 -20dB 左右——听得见，又不会变 /s/。

用法（必须用 kokoro venv）：
  C:\\Users\\robb\\opt\\kokoro\\venv\\Scripts\\python.exe tools/tts/fix_wordfinal_theta.py ^
      --word south --target-db -20 --syl-speed 0.92 --out <仓库根>

产物写到 <out>/AnkiDroid/src/main/assets/audio/us/<slug>.mp3 与 syl/<slug>_0.mp3，
同时同步 docs/viki/wordbank/media 下同名 south-us.mp3（闸门 L0 要求两份同字节）。
"""
import argparse, glob, os, shutil, subprocess, sys
import numpy as np
import soundfile as sf
from kokoro_onnx import Kokoro

MODEL = r"C:\Users\robb\opt\kokoro\kokoro-v1.0.onnx"
VOICES = r"C:\Users\robb\opt\kokoro\voices-v1.0.bin"
FF = r"C:\Users\robb\opt\ffmpeg\ffmpeg.exe"


def fricative_region(x, sr):
    fr = int(sr * 0.01); n = len(x) // fr
    rms = np.array([np.sqrt((x[i * fr:(i + 1) * fr] ** 2).mean()) for i in range(n)])
    peak = rms.max()
    i = n - 1
    while i > 0 and rms[i] < peak * 0.25:
        i -= 1
    start = (i + 1) * fr
    j = n - 1
    while j > 0 and rms[j] < peak * 0.005:
        j -= 1
    return start, min(len(x), (j + 1) * fr), peak


def boost_tail(x, sr, target_db, max_gain=4.0):
    start, end, peak = fricative_region(x, sr)
    if end - start < 32:
        return x, None
    cur = np.sqrt((x[start:end] ** 2).mean()) + 1e-12
    gain = min((peak * 10 ** (target_db / 20)) / cur, max_gain)
    ramp_in, ramp_out = int(sr * 0.03), int(sr * 0.02)
    w = np.ones(end - start)
    w[:ramp_in] = np.linspace(0, 1, ramp_in) ** 0.5
    w[-ramp_out:] = np.linspace(1, 0, ramp_out) ** 0.5
    y = x.copy()
    y[start:end] = y[start:end] * (1 + (gain - 1) * w)
    m = np.abs(y).max()
    if m > 0.95:
        y *= 0.95 / m
    return y, (start / sr, end / sr, 20 * np.log10(gain))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--word", required=True)
    ap.add_argument("--voice", default="af_heart")
    ap.add_argument("--target-db", type=float, default=-20.0)
    ap.add_argument("--speed", type=float, default=1.0)
    ap.add_argument("--syl-speed", type=float, default=-1.0, help="<=0 表示不重做音节切片")
    ap.add_argument("--out", default=".")
    args = ap.parse_args()

    k = Kokoro(MODEL, VOICES)
    slug = args.word.lower().replace(" ", "_")
    audio_dir = os.path.join(args.out, "AnkiDroid/src/main/assets/audio")
    tmp = os.path.join(os.environ.get("TEMP", "."), "theta_fix")
    os.makedirs(tmp, exist_ok=True)

    def render(speed, dst):
        ipa = k.tokenizer.phonemize(args.word, "en-us")
        x, sr = k.create(args.word, voice=args.voice, speed=speed, lang="en-us")
        y, info = boost_tail(x, sr, args.target_db)
        wav = os.path.join(tmp, os.path.basename(dst) + ".wav")
        sf.write(wav, y, sr)
        subprocess.run([FF, "-y", "-i", wav, "-b:a", "64k", "-ac", "1", "-ar", "24000", dst],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        print(f"{dst}  ipa={ipa} dur={len(x)/sr:.3f}s "
              f"θ增益={info[2]:+.1f}dB 尾段={info[0]:.2f}-{info[1]:.2f}s" if info
              else f"{dst} 未检出摩擦尾段")

    render(args.speed, os.path.join(audio_dir, "us", slug + ".mp3"))
    if args.syl_speed > 0:
        render(args.syl_speed, os.path.join(audio_dir, "syl", slug + "_0.mp3"))

    # 闸门 L0：apkg media 与 assets 必须同字节
    for m in glob.glob(os.path.join(args.out, "docs/viki/wordbank/media/*/audio",
                                    slug + "-us.mp3")):
        shutil.copyfile(os.path.join(audio_dir, "us", slug + ".mp3"), m)
        print("synced", m)


if __name__ == "__main__":
    sys.exit(main())
