"""L3 听写闸门：把音频真的听一遍，与应该读出来的文本比对。

两种模式：
  words      —— 审已有整词 mp3（docs/viki/wordbank/media/<CODE>/audio/*.mp3），不需要引擎
  sentences  —— 审整句：用 Kokoro（sherpa-onnx）现场合成再听写；缺依赖时明确 skip，不静默放过

判定（words）：
  ok          完全一致（允许冠词差、单复数/时态）
  inflection  单复数/时态差异（放过）
  trailing    词后多音节 —— club→"clubby" 这类，**一律 fail**
  drop/other  缺词或换词，人工看后才能放（默认 fail）

判定（sentences）：逐词比对，多词=extra、缺内容词=drop、换词=replace，任一即 fail。

用法：
  python3 checks_asr.py --root <repo> --mode words --lang us [--limit 50] [--workers 4]
  python3 checks_asr.py --root <repo> --mode sentences --kokoro-dir <dir> --voice 3
"""
from __future__ import annotations

import glob
import json
import os
import re
import subprocess
import tempfile

STOPWORDS = {"a", "an", "the", "to", "of", "and", "is", "are", "in", "on", "at", "it", "this", "that"}


def norm(s: str) -> str:
    s = (s or "").lower().replace("’", "'")
    s = re.sub(r"[^a-z0-9' ]", " ", s)
    s = s.replace("'", "")
    return " ".join(s.split())


def _tail_variants():
    return ("s", "es", "d", "ed", "ing")


def word_verdict(word: str, asr: str):
    w = norm(word.replace("_", " ")).replace(" ", "") if " " not in word.replace("_", " ") else norm(word.replace("_", " "))
    a = norm(asr)
    if not a:
        return "drop", ""
    a2 = re.sub(r"^(a|an|the) ", "", a)
    if a2 == norm(word.replace("_", " ")):
        return "ok", ""
    ww = norm(word.replace("_", " "))
    if a2 == ww:
        return "ok", ""
    for suf in _tail_variants():
        if a2 == ww + suf or a2.rstrip("e") == ww.rstrip("e") + suf:
            return "inflection", suf
    if a2.startswith(ww + " "):
        return "trailing", a2[len(ww):].strip()
    if a2.startswith(ww) and len(a2) > len(ww):
        tail = a2[len(ww):]
        if tail in ("s", "es", "d", "ed"):
            return "inflection", tail
        return "trailing", tail
    return "other", ""


def sent_verdict(ref: str, asr: str):
    r = norm(ref).split()
    a = norm(asr).split()
    if not a:
        return "drop", {"ref": r, "asr": a}
    missing = [t for t in r if t not in a and t not in STOPWORDS]
    extra = [t for t in a if t not in r and t not in STOPWORDS]
    if not missing and not extra:
        return "ok", {"ref": r, "asr": a}
    if missing and len(missing) <= len(r) // 3 and not extra:
        return "drop", {"ref": r, "asr": a, "missing": missing}
    if not missing and extra:
        return "extra", {"ref": r, "asr": a, "extra": extra}
    return "replace", {"ref": r, "asr": a, "missing": missing, "extra": extra}


_MODEL = None


def _init_model(name: str):
    global _MODEL
    from faster_whisper import WhisperModel
    os.environ.setdefault("HF_ENDPOINT", "https://hf-mirror.com")
    _MODEL = WhisperModel(name, device="cpu", compute_type="int8", cpu_threads=1)


def decode_to_f32(path: str):
    import numpy as np
    import checks_static
    exe = checks_static.ffmpeg_exe() or "ffmpeg"
    p = subprocess.run([exe, "-v", "quiet", "-i", path, "-f", "f32le",
                        "-ac", "1", "-ar", "16000", "-"], capture_output=True)
    return np.frombuffer(p.stdout, dtype=np.float32)


def transcribe(path: str) -> str:
    audio = decode_to_f32(path)
    segs, _ = _MODEL.transcribe(audio, language="en", beam_size=1, vad_filter=False,
                                without_timestamps=True, condition_on_previous_text=False)
    return " ".join(s.text.strip() for s in segs).strip()


# —— 句子合成：Kokoro via sherpa-onnx ——

def synth_sentence(kokoro_dir: str, text: str, voice: int, speed: float, out_wav: str) -> bool:
    try:
        import sherpa_onnx
    except Exception:
        return False
    try:
        model = os.path.join(kokoro_dir, "model.int8.onnx")
        voices = os.path.join(kokoro_dir, "voices.bin")
        tokens = os.path.join(kokoro_dir, "tokens.txt")
        cfg = sherpa_onnx.OfflineTtsConfig(
            model=sherpa_onnx.OfflineTtsModelConfig(
                kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
                    model=model, voices=voices, tokens=tokens,
                    data_dir=os.path.join(kokoro_dir, "espeak-ng-data"),
                    dict_dir=os.path.join(kokoro_dir, ""),
                ),
                num_threads=2, provider="cpu",
            ),
            max_num_sentences=1,
        )
        tts = sherpa_onnx.OfflineTts(cfg)
        audio = tts.generate(text, sid=voice, speed=speed)
        import wave
        import numpy as np
        with wave.open(out_wav, "wb") as f:
            f.setnchannels(1)
            f.setsampwidth(2)
            f.setframerate(audio.sample_rate)
            f.writeframes((np.array(audio.samples) * 32767).astype("int16").tobytes())
        return True
    except Exception:
        return False


def _collect_word_files(root: str, lang: str):
    base = os.path.join(root, "docs", "viki", "wordbank", "media")
    pat = f"*-{lang}.mp3"
    return sorted(glob.glob(os.path.join(base, "*", "audio", pat)))


def _collect_sentences(root: str):
    base = os.path.join(root, "docs", "viki", "wordbank")
    out = []
    for path in sorted(glob.glob(os.path.join(base, "*.json"))):
        name = os.path.basename(path)
        if name.startswith("_"):
            continue
        try:
            data = json.load(open(path, encoding="utf-8"))
        except Exception:
            continue
        if "units" not in data:
            continue
        for unit in data["units"]:
            for w in unit.get("words") or []:
                s = (w.get("example_en") or "").strip()
                if s:
                    out.append((w.get("word", ""), s))
    return out


def run(root: str, mode: str = "words", lang: str = "us", model_name: str = "base.en",
        limit: int = 0, cache_dir: str | None = None, kokoro_dir: str | None = None,
        voice: int = 3, speed: float = 0.9) -> dict:
    try:
        import faster_whisper  # noqa: F401
    except Exception as e:
        return {"level": "L3", "name": "听写", "status": "skip",
                "summary": f"缺 faster_whisper：{e}（装 requirements 后重跑；不允许静默放过）",
                "items": [], "meta": {"mode": mode}}

    cache_dir = cache_dir or os.path.join(tempfile.gettempdir(), "viki_gate_asr")
    os.makedirs(cache_dir, exist_ok=True)
    _init_model(model_name)

    rows, fails, warns = [], [], []

    if mode == "words":
        files = _collect_word_files(root, lang)
        if limit:
            files = files[:limit]
        for path in files:
            word = os.path.basename(path)[:-4].rsplit("-", 1)[0]
            try:
                text = transcribe(path)
            except Exception as e:
                fails.append({"kind": "asr_error", "file": os.path.relpath(path, root), "err": str(e)})
                continue
            v, tail = word_verdict(word, text)
            rows.append({"word": word, "asr": text, "verdict": v, "tail": tail})
            if v in ("trailing", "drop", "replace", "other"):
                fails.append({"kind": "asr_" + v, "word": word, "asr": text, "tail": tail,
                              "file": os.path.relpath(path, root)})
    else:
        if not kokoro_dir or not os.path.isdir(kokoro_dir):
            return {"level": "L3", "name": "听写", "status": "skip",
                    "summary": "sentences 模式需 --kokoro-dir（含 model.int8.onnx / voices.bin / espeak-ng-data），"
                               "本机缺依赖即 skip，视为未通关",
                    "items": [], "meta": {"mode": mode}}
        items = _collect_sentences(root)
        if limit:
            items = items[:limit]
        tmp = os.path.join(cache_dir, "sent.wav")
        for i, (word, sent) in enumerate(items):
            ok = synth_sentence(kokoro_dir, sent, voice, speed, tmp)
            if not ok:
                return {"level": "L3", "name": "听写", "status": "skip",
                        "summary": "sherpa-onnx 合成不可用（缺包或模型路径不对），句子级未通关",
                        "items": fails, "meta": {"mode": mode}}
            try:
                text = transcribe(tmp)
            except Exception as e:
                fails.append({"kind": "asr_error", "sentence": sent, "err": str(e)})
                continue
            v, detail = sent_verdict(sent, text)
            rows.append({"word": word, "sentence": sent, "asr": text, "verdict": v})
            if v != "ok":
                fails.append({"kind": "sent_" + v, "sentence": sent, "asr": text, "detail": detail})

    # 断点缓存
    cache = os.path.join(cache_dir, f"l2_{mode}_{lang}.jsonl")
    with open(cache, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")

    counts = {}
    for r in rows:
        counts[r["verdict"]] = counts.get(r["verdict"], 0) + 1
    status = "fail" if fails else ("warn" if warns else "ok")
    return {
        "level": "L3",
        "name": "听写",
        "status": status,
        "summary": f"{mode}/{lang} 共 {len(rows)} 条；" + "、".join(f"{k} {v}" for k, v in sorted(counts.items())),
        "items": fails + warns,
        "meta": {"mode": mode, "lang": lang, "cache": cache, "counts": counts},
    }
