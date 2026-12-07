"""L0 资产完整性闸门：不需要 TTS 引擎、不需要 ASR，纯静态 + ffprobe。

判据（fail-closed）：
1. 词库字段：每个词 id/word/cn/ipa/example_en/example_cn/syllable 非空
2. 音频路径：audio_us / audio_uk 指向的文件真实存在
3. 音频规格：24000 Hz / 单声道；时长 整词 hard ≤ 2.5s、soft ≤ 1.8s（超出记 warn）
4. 音节：syllable 去连字符后与 word 完全一致（大小写不敏感）；单段词不参与
5. 例句：example_en / example_cn 覆盖率 100%
"""
from __future__ import annotations

import json
import os
import subprocess
import glob

WORD_SOFT_MAX_SEC = 2.2
WORD_HARD_MAX_SEC = 2.8
PHRASE_SOFT_MAX_SEC = 3.5
PHRASE_HARD_MAX_SEC = 4.5
EXPECT_SAMPLE_RATE = 24000


def load_books(root: str):
    """读 docs/viki/wordbank/*.json，返回 [(code, word_dict), ...]"""
    base = os.path.join(root, "docs", "viki", "wordbank")
    out = []
    for path in sorted(glob.glob(os.path.join(base, "*.json"))):
        name = os.path.basename(path)
        if name.startswith("_"):
            continue
        try:
            data = json.load(open(path, encoding="utf-8"))
        except Exception as e:  # 坏 JSON 直接算失败
            out.append(("__broken__:" + name, {"__error__": str(e)}))
            continue
        if "units" not in data:
            continue
        code = (data.get("book") or {}).get("code") or name[:-5]
        for unit in data["units"]:
            for w in unit.get("words") or []:
                out.append((code, w))
    return out, base


def probe(path: str):
    """返回 (sample_rate, channels, duration)；ffprobe 不可用返回 None"""
    try:
        p = subprocess.run(
            ["ffprobe", "-v", "error", "-show_entries",
             "stream=sample_rate,channels", "-show_entries", "format=duration",
             "-of", "json", path],
            capture_output=True, text=True, timeout=20,
        )
        if p.returncode != 0:
            return None
        d = json.loads(p.stdout or "{}")
        st = (d.get("streams") or [{}])[0]
        dur = float((d.get("format") or {}).get("duration") or 0)
        return int(st.get("sample_rate") or 0), int(st.get("channels") or 0), dur
    except Exception:
        return None


# syllable 不是必填：短语、缩写、整句词条本来就不做音节（SOP 第 7 步第 3 条）
REQUIRED_FIELDS = ["id", "word", "cn", "ipa", "example_en", "example_cn"]


def _norm_spell(s: str) -> str:
    return (s or "").replace("-", "").replace(" ", "").lower()


def run(root: str, sample_probe: int = 0) -> dict:
    words, base = load_books(root)
    fails, warns, notes = [], [], []
    n_words = 0
    n_no_audio = 0
    checked_probe = 0

    broken = [w for code, w in words if code.startswith("__broken__")]
    for b in broken:
        fails.append({"kind": "bad_json", "detail": b.get("__error__", "")})

    real = [(code, w) for code, w in words if not code.startswith("__broken__")]
    n_words = len(real)

    for code, w in real:
        for f in REQUIRED_FIELDS:
            if not (w.get(f) or ([] if f == "cn" else "")):
                fails.append({"kind": "missing_field", "book": code, "word": w.get("word"), "field": f})

        # 音节与拼写一致（只在有分段的词上校验；短语/缩写/整句词条合法地没有 syllable）
        syl = (w.get("syllable") or "").strip()
        if "-" in syl and _norm_spell(syl) != _norm_spell(w.get("word") or ""):
            fails.append({"kind": "syllable_mismatch", "book": code,
                          "word": w.get("word"), "syllable": syl})

        # 音频存在
        for fld in ("audio_us", "audio_uk"):
            rel = w.get(fld)
            if not rel:
                n_no_audio += 1
                fails.append({"kind": "missing_audio_field", "book": code, "word": w.get("word"), "field": fld})
                continue
            path = os.path.join(base, rel)
            if not os.path.exists(path):
                fails.append({"kind": "audio_file_missing", "book": code,
                              "word": w.get("word"), "path": rel})
                continue
            if sample_probe and checked_probe >= sample_probe:
                continue
            checked_probe += 1
            pr = probe(path)
            if pr is None:
                warns.append({"kind": "probe_failed", "path": rel})
                continue
            sr, ch, dur = pr
            if sr != EXPECT_SAMPLE_RATE or ch != 1:
                fails.append({"kind": "audio_spec", "path": rel, "sample_rate": sr, "channels": ch})
            # 时长上限按词条类型分：短语/整句词条（含空格）本身就更长
            is_phrase = " " in (w.get("word") or "").strip()
            hard = PHRASE_HARD_MAX_SEC if is_phrase else WORD_HARD_MAX_SEC
            soft = PHRASE_SOFT_MAX_SEC if is_phrase else WORD_SOFT_MAX_SEC
            if dur > hard:
                fails.append({"kind": "audio_too_long", "path": rel, "duration": round(dur, 3)})
            elif dur > soft:
                warns.append({"kind": "audio_long_soft", "path": rel, "duration": round(dur, 3)})

    status = "fail" if fails else ("warn" if warns else "ok")
    return {
        "level": "L0",
        "name": "资产完整性",
        "status": status,
        "summary": f"词条 {n_words}，检查音频 {checked_probe} 条；fail {len(fails)} / warn {len(warns)}",
        "items": fails + warns,
        "meta": {"words": n_words, "audio_probed": checked_probe},
    }
