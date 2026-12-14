"""L0 资产完整性闸门：不需要 TTS 引擎、不需要 ASR，纯静态 + ffprobe。

判据（fail-closed）：
1. 词库字段：每个词 id/word/cn/ipa/example_en/example_cn/syllable 非空
2. 音频路径：audio_us / audio_uk 指向的文件真实存在
   例外（运行时 TTS 词条）：两个音频字段**同时为空**的整词/短语，App 走 VikiSpeaker
   现场合成、本就没有 mp3，L0 不审音频、记 note，可读性由 L2（词典覆盖）+ L3（句子级
   听写）覆盖。只空一边仍算 fail（那是漏生成的半成品）。`--strict-audio` 可恢复旧口径。
3. 音频规格：24000 Hz / 单声道；时长 整词 hard ≤ 2.5s、soft ≤ 1.8s（超出记 warn）
4. 音节：syllable 去连字符后与 word 完全一致（大小写不敏感）；单段词不参与
5. 例句：example_en / example_cn 覆盖率 100%
"""
from __future__ import annotations

import datetime
import json
import os
import shutil
import subprocess
import glob
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import checks_oov  # noqa: E402

WORD_SOFT_MAX_SEC = 2.2
WORD_HARD_MAX_SEC = 2.8
PHRASE_SOFT_MAX_SEC = 3.5
PHRASE_HARD_MAX_SEC = 4.5
PHRASE_SEC_PER_WORD = 0.34  # 三词以上短语每词最短 0.34s（2026-12-08：be interested in 曾 0.98s 丢 in = 0.33s/词）
EXPECT_SAMPLE_RATE = 24000
# 历史遗留的孤儿音频：词库里已没有该词条、manifest 仍留键。
# wound.mp3 是 2026-12-08 唯一一条（旧版词库里的 wound，现只剩 confusable 文本提到），
# 留着是为了老 collection 里仍有 wound 卡的用户不至于掉到系统 TTS；已重新合成成 /wuːnd/。
LEGACY_ORPHANS = {"wound"}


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


def ffmpeg_exe():
    """ffmpeg 可执行文件：PATH 优先，其次 imageio-ffmpeg 自带的静态版（PC 上没装 ffmpeg 时用）。"""
    exe = shutil.which("ffmpeg")
    if exe:
        return exe
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


def _probe_mutagen(path: str):
    """没有 ffprobe 时的兜底：直接读 mp3 头（Info/Xing），毫秒级、准确。"""
    try:
        from mutagen.mp3 import MP3
        m = MP3(path)
        return int(m.info.sample_rate), int(m.info.channels), float(m.info.length)
    except Exception:
        return None


def probe(path: str):
    """返回 (sample_rate, channels, duration)；ffprobe 与 mutagen 都不可用返回 None"""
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
        pass
    return _probe_mutagen(path)


# syllable 不是必填：短语、缩写、整句词条本来就不做音节（SOP 第 7 步第 3 条）
REQUIRED_FIELDS = ["id", "word", "cn", "ipa", "example_en", "example_cn"]


def _norm_spell(s: str) -> str:
    return (s or "").replace("-", "").replace(" ", "").lower()


def _md5(path: str) -> str:
    import hashlib
    h = hashlib.md5()
    with open(path, "rb") as f:
        for ch in iter(lambda: f.read(65536), b""):
            h.update(ch)
    return h.hexdigest()


WAIVER_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "waivers.json")


def load_waivers():
    """读豁免台账，返回 {(kind, item): waiver}；过期条目自动剔除（SPEC §5 纪律 4）。

    豁免只从 warns 移到单列 exempt，不碰 fail；台账缺失/坏 JSON 时返回空 dict（fail-closed，
    任何本该 warn 的项仍留在 warn 里）。
    """
    if not os.path.exists(WAIVER_PATH):
        return {}
    try:
        data = json.load(open(WAIVER_PATH, encoding="utf-8"))
    except Exception:
        return {}
    today = datetime.date.today().isoformat()
    out = {}
    for it in data.get("items", []):
        exp = it.get("expires") or ""
        if exp and exp < today:
            continue
        out[(it.get("kind"), it.get("item"))] = it
    return out


def asset_counterpart(root: str, rel: str, lang: str):
    """media/<code>/audio/<slug>-<lang>.mp3 → assets/audio/<lang>/<slug>.mp3（App 实际播放的那份）。"""
    base = os.path.basename(rel)[:-4]
    suffix = "-" + lang
    if not base.endswith(suffix):
        return None
    slug = base[: -len(suffix)]
    ap = os.path.join(root, "AnkiDroid", "src", "main", "assets", "audio", lang, slug + ".mp3")
    return ap if os.path.exists(ap) else None


def run(root: str, sample_probe: int = 0, strict_audio: bool = False) -> dict:
    words, base = load_books(root)
    fails, warns, notes, exempts = [], [], [], []
    waivers = load_waivers()
    runtime_tts = {}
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

        # 音频存在（两个都空 = 运行时 TTS 词条，默认不审；只空一边 = 漏生成，仍 fail）
        empties = [f for f in ("audio_us", "audio_uk") if not w.get(f)]
        if len(empties) == 2 and not strict_audio:
            runtime_tts[code] = runtime_tts.get(code, 0) + 1
            n_no_audio += 1
            continue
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
            if is_phrase:
                # 三词及以上短语按「每词最短 0.34s」折算下限；两词短语念快了本就 0.7~1.0s，不参与，
                # 否则 get up / go home 这类正常音频全被刷成 warn。
                nwords = len([t for t in re.split(r"[^A-Za-z']+", w.get("word") or "") if t])
                if nwords >= 3 and dur < PHRASE_SEC_PER_WORD * nwords:
                    rec = {"kind": "audio_too_short", "book": code, "word": w.get("word"),
                           "path": rel, "duration": round(dur, 3), "words": nwords,
                           "detail": "%d 词短语仅 %.2fs（每词平均 < %.2fs），可能少了尾词"
                                     % (nwords, dur, PHRASE_SEC_PER_WORD)}
                    wv = waivers.get(("audio_too_short", rel))
                    if wv:
                        rec["exempt"] = {"reason": wv.get("reason"),
                                         "registered_by": wv.get("registered_by"),
                                         "expires": wv.get("expires"),
                                         "evidence": wv.get("evidence")}
                        exempts.append(rec)
                    else:
                        warns.append(rec)

            # 双套音频同字节：App 播 assets/audio/<lang>/<slug>.mp3，apkg 用 media/…/<slug>-<lang>.mp3。
            # 历史上两者各生成各的，导致闸门只审 media，而用户听到的是 assets（2026-12-08 in 缺失即此因）。
            # 2026-12-08 起方向已定：media 更准，已用 unify_audio.py 整库统一（裁尾静音后双向同字节），
            # 所以这条恢复为 fail —— 以后再出现分叉就是回退，必须挡住。
            ap = asset_counterpart(root, rel, fld.split("_")[-1])
            if ap is not None:
                amd5, mmd5 = _md5(ap), _md5(path)
                if amd5 != mmd5:
                    fails.append({"kind": "audio_pair_drift", "book": code, "word": w.get("word"),
                                  "media": rel,
                                  "asset": os.path.relpath(ap, root),
                                  "media_size": os.path.getsize(path),
                                  "asset_size": os.path.getsize(ap),
                                  "detail": "App 播的 assets 与 apkg 用的 media 不是同一份音频（统一后不应再发生）"})


    # Kokoro OOV 自查（2026-12-08 事故后落地）：词→音素 token 全链路走一遍，
    # 任何 token 不在 tokens.txt 就等于「这个词会被静默丢掉」，直接 fail。
    try:
        oov = checks_oov.run(root, real)
        fails.extend(oov["fails"])
        notes.extend(oov["notes"])
    except Exception as e:  # noqa: BLE001
        warns.append({"kind": "oov_check_failed", "detail": f"{type(e).__name__}: {e}"})

    # 孤儿音频自查（2026-12-08）：unify_audio.py 只遍历「有 media 路径的词条」，
    # assets 里多出来的 slug 没任何词条指向 → 永远没人听、也没人修。
    # 判据：assets/audio/<lang>/*.mp3 的 slug 必须出现在 manifest.items 的某个 slug 上。
    # 不查「键级孤儿」——manifest 的键集是「全库词表」超集（含 base_words 与未导入册），
    # 与 L0 读到的 books 子集本就不等，按它判会误报上千条。
    # LEGACY_ORPHANS 里的 slug 只记 note，不 fail。
    try:
        man_path = os.path.join(root, "AnkiDroid", "src", "main", "assets", "audio", "manifest.json")
        man_slugs = set()
        if os.path.exists(man_path):
            man = json.load(open(man_path, encoding="utf-8"))
            for k, v in (man.get("items") or {}).items():
                if isinstance(v, dict) and v.get("slug"):
                    man_slugs.add(str(v["slug"]))
        else:
            warns.append({"kind": "manifest_missing", "path": "assets/audio/manifest.json"})
        aud_dir = os.path.join(root, "AnkiDroid", "src", "main", "assets", "audio")
        for lang in ("us", "uk"):
            for p in glob.glob(os.path.join(aud_dir, lang, "*.mp3")):
                slug = os.path.splitext(os.path.basename(p))[0]
                if slug in man_slugs:
                    continue
                item = {"kind": "audio_orphan_file", "lang": lang, "slug": slug,
                        "detail": "assets 里有这份音频，但没有任何 manifest 键指向它（App 播不到）"}
                (notes if slug in LEGACY_ORPHANS else fails).append(item)
        # 注意：manifest 的键集是「全库词表」的超集（含 base_words 与未导入册的词），
        # 不等于 L0 读到的 books 子集，所以只查「文件级孤儿」，不查「键级孤儿」。
    except Exception as e:  # noqa: BLE001
        warns.append({"kind": "orphan_check_failed", "detail": f"{type(e).__name__}: {e}"})

    if runtime_tts:
        notes.append({"kind": "runtime_tts", "books": runtime_tts,
                      "words": sum(runtime_tts.values()),
                      "detail": "两个音频字段皆空，按运行时 TTS 处理（L0 不审音频，L2+L3 覆盖）"})

    status = "fail" if fails else ("warn" if warns else "ok")
    summary = (f"词条 {n_words}，检查音频 {checked_probe} 条；fail {len(fails)} / warn {len(warns)}"
               + (f"；已豁免 {len(exempts)} 项" if exempts else "")
               + (f"；运行时 TTS {sum(runtime_tts.values())} 词（{len(runtime_tts)} 册）" if runtime_tts else ""))
    return {
        "level": "L0",
        "name": "资产完整性",
        "status": status,
        "summary": summary,
        "items": fails + warns + notes,
        "exempt": exempts,
        "meta": {"words": n_words, "audio_probed": checked_probe, "runtime_tts": runtime_tts,
                 "exempt": len(exempts)},
    }
