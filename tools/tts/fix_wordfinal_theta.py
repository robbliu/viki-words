#!/usr/bin/env python3
"""词尾 /θ/ 太轻的修复：重新合成 + 摩擦尾段平滑增益。

背景（2026-12-10）：af_heart 对「词尾 /θ/」普遍压得很低。全库扫 46 个 -th 结尾的美音词，
θ 相对元音峰值的中位约 -25dB，但 south / mouth / earth / with / north / health / both 等
17 条低到 -31 ~ -41dB，真机上听着「th 没了」（用户报 south）。
词末 /s/ 在同库约 -10dB，本脚本把 θ 抬到 -20dB 左右——听得见，又不会变 /s/。

用法（必须用 kokoro venv）：
  C:\\Users\\robb\\opt\\kokoro\\venv\\Scripts\\python.exe tools/tts/fix_wordfinal_theta.py ^
      --word south --out <仓库根>
批量（空格分隔多个词/短语）：
      --word "south mouth earth ..." --batch

产物写到 <out>/AnkiDroid/src/main/assets/audio/us/<slug>.mp3；
音节分片按现有 syl/<slug>_<i>.mp3 的个数全部重做（θ 落在最后一个分片的尾音上，
只做 _0 会留下旧分片，所以整组分片一起重建）；
同时同步 docs/viki/wordbank/media 下同名 <slug>-us.mp3（闸门 L0 要求两份同字节）。
"""
import argparse, glob, os, shutil, subprocess, sys
import numpy as np
import soundfile as sf
from kokoro_onnx import Kokoro

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from syllabify import split_syllables  # noqa: E402

MODEL = r"C:\Users\robb\opt\kokoro\kokoro-v1.0.onnx"
VOICES = r"C:\Users\robb\opt\kokoro\voices-v1.0.bin"
FF = r"C:\Users\robb\opt\ffmpeg\ffmpeg.exe"

# kokoro 的音素表里 ʧ/ʤ/ɾ 写法与 tokenizer 输出不同，沿用生成流水线的归一
NORM = {"tʃ": "ʧ", "dʒ": "ʤ", "ɾ": "t"}


def norm(s):
    for a, b in NORM.items():
        s = s.replace(a, b)
    return s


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
    # 只抬不压：合成出来本来就够响（≥ target）就原样保留，否则会被压成更闷的尾音
    gain = min(max((peak * 10 ** (target_db / 20)) / cur, 1.0), max_gain)
    ramp_in, ramp_out = int(sr * 0.03), int(sr * 0.02)
    w = np.ones(end - start)
    w[:ramp_in] = np.linspace(0, 1, ramp_in) ** 0.5
    w[-ramp_out:] = np.linspace(0, 1, ramp_out) ** 0.5
    y = x.copy()
    y[start:end] = y[start:end] * (1 + (gain - 1) * w)
    m = np.abs(y).max()
    if m > 0.95:
        y *= 0.95 / m
    return y, (start / sr, end / sr, 20 * np.log10(gain))


def theta_db(path):
    """尾段摩擦相对元音峰值的 dB（负得越多越听不见）。"""
    x, sr = sf.read(path, dtype="float32")
    if x.ndim > 1:
        x = x.mean(axis=1)
    start, end, peak = fricative_region(x, sr)
    if end - start < 32:
        return None
    cur = np.sqrt((x[start:end] ** 2).mean()) + 1e-12
    return 20 * np.log10(cur / peak)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--word", required=True, help="多个词用空格分隔，配合 --batch")
    ap.add_argument("--batch", action="store_true")
    ap.add_argument("--voice", default="af_heart")
    ap.add_argument("--target-db", type=float, default=-20.0)
    ap.add_argument("--speed", type=float, default=1.0)
    ap.add_argument("--syl-speed", type=float, default=0.92, help="<=0 表示不重做音节分片")
    ap.add_argument("--out", default=".")
    args = ap.parse_args()

    k = Kokoro(MODEL, VOICES)
    tmp = os.path.join(os.environ.get("TEMP", "."), "theta_fix")
    os.makedirs(tmp, exist_ok=True)
    audio_dir = os.path.join(args.out, "AnkiDroid/src/main/assets/audio")

    def synth_phonemes(ph, speed, dst):
        x, sr = k.create(ph, voice=args.voice, speed=speed, is_phonemes=True, trim=True)
        x = np.asarray(x, dtype="float32")
        y, info = boost_tail(x, sr, args.target_db)
        wav = os.path.join(tmp, os.path.basename(dst) + ".wav")
        sf.write(wav, y, sr)
        subprocess.run([FF, "-y", "-i", wav, "-b:a", "64k", "-ac", "1", "-ar", "24000", dst],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        return len(x) / sr, info

    def fix(word):
        slug = word.lower().replace(" ", "_")
        ph = norm("".join(k.tokenizer.phonemize(word, "en-us")))
        whole = os.path.join(audio_dir, "us", slug + ".mp3")
        before = theta_db(whole) if os.path.exists(whole) else None
        dur, info = synth_phonemes(ph, args.speed, whole)
        after = theta_db(whole)
        print(f"{word:<14} ipa={ph:<22} {dur:.2f}s  "
              f"θ {before if before is None else round(before,1)} -> "
              f"{None if after is None else round(after,1)} dB  gain="
              f"{None if info is None else round(info[2],1)}")

        # 音节分片：按库里已有的分片个数重建整套（θ 在最后一个分片）
        if args.syl_speed > 0:
            pat = os.path.join(audio_dir, "syl", slug + "_*.mp3")
            files = sorted(glob.glob(pat), key=lambda p: int(p.rsplit("_", 1)[-1].split(".")[0]))
            if files:
                syls = [norm(s) for s in split_syllables(ph)]
                if len(syls) != len(files):
                    print(f"  !! 音节数 {len(syls)} != 现有分片 {len(files)}，跳过分片重建：{syls}")
                else:
                    # 只重建带 θ/ð 的分片：其余分片本来就没问题，重合成会顺带改动重音标记，
                    # 反而把好音节改坏（2026-12-10 实测 seventieth_0/_1 因此变声）
                    for i, (s, f) in enumerate(zip(syls, files)):
                        if "θ" not in s and "ð" not in s:
                            continue
                        d, inf = synth_phonemes(s, args.syl_speed, f)
                        print(f"  syl{i:<2} {s:<12} {d:.2f}s")

        # 闸门 L0：apkg media 与 assets 必须同字节
        for m in glob.glob(os.path.join(args.out, "docs/viki/wordbank/media/*/audio",
                                        slug + "-us.mp3")):
            shutil.copyfile(whole, m)

    words = [w.strip() for w in args.word.split(",") if w.strip()] if args.batch else [args.word]
    for w in words:
        fix(w)


if __name__ == "__main__":
    sys.exit(main())
