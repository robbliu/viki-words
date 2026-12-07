"""L3 听写闸门：把音频真的听一遍，与应该读出来的文本比对。

两种模式：
  words      —— 审已有整词 mp3（docs/viki/wordbank/media/<CODE>/audio/*.mp3），不需要引擎
  sentences  —— 审整句：用 Kokoro（sherpa-onnx）现场合成再听写；缺依赖时明确 skip，不静默放过

判定（words，2026-12-08 重写）：
  隔离环境下的单词 ASR 噪声极大（base.en 把 four 听成 "4"、write 听成 "Right"、
  your 听成 "You're"），按字面比对时 1452 条里 146 条"失败"，其中绝大部分是模型问题
  而不是音频问题。所以判定改成"证据分层"：

  ok          —— 归一后一致：数字/序数、英式美式拼写、缩写（Dr./doctor）、字母名（bee/B）、
                 冠词、所有格 's、分词/拼写变体（schoolbag/school bag），或**同音**：
                 两边命中同一套粗粒度音标键（音标取自 assets 里那份词典，不是手写表），
                 如 write/right、buy/bye、know/no、your/you're
  inflection  —— 单复数/时态差异（放过，计入统计）
  trailing    —— 单词条目多读了音节（club→"clubby"），**fail**：这是已知的音频缺陷类型
  drop        —— 一个字都没听出来（空串），**fail**：等于是哑音/损坏
  suspect     —— 既对不上也说不清（cat→"Kate"、bear→"There"、mum→"None"），
                 记 warn 留清单人工过耳；spec 写明这是弱模型固有噪声，不拦包

判定（sentences）：逐词比对，多词=extra、缺内容词=drop、换词=replace。
  校准见 sent_verdict 注释（0.90 相似度 + 只看长内容词消失）。

用法：
  python3 checks_asr.py --root <repo> --mode words --lang us [--limit 50] [--lexicon-dir <dir>]
  python3 checks_asr.py --root <repo> --mode sentences --kokoro-dir <dir> --voice 3
"""
from __future__ import annotations

import glob
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

STOPWORDS = {"a", "an", "the", "to", "of", "and", "is", "are", "in", "on", "at", "it", "this", "that"}

# —— 词形归一用的数据表（确定性映射，不是"猜"）——
CARD = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen "
        "fifteen sixteen seventeen eighteen nineteen").split()
NUM = {w: str(i) for i, w in enumerate(CARD)}
TENS = {"twenty": 20, "thirty": 30, "forty": 40, "fifty": 50, "sixty": 60,
        "seventy": 70, "eighty": 80, "ninety": 90}
NUM.update({k: str(v) for k, v in TENS.items()})
NUM.update({"hundred": "100", "thousand": "1000"})

ORD = {"first": "1", "second": "2", "third": "3", "fifth": "5", "eighth": "8",
       "ninth": "9", "twelfth": "12", "fourth": "4", "sixth": "6", "seventh": "7",
       "tenth": "10", "eleventh": "11"}
for i, w in enumerate(CARD):
    if i:
        ORD.setdefault(w + "th", str(i))
for k, v in TENS.items():
    ORD[k + "th"] = str(v)

ABBR = {"dr": "doctor", "mr": "mister", "mrs": "missus", "ms": "miss", "st": "saint",
        "am": "a m", "pm": "p m", "ok": "okay"}
LETTER_NAMES = ("a bee see dee e ef gee aitch eye jay kay el em en oh pea cue ar ess tee you vee "
                "doubleyou ex why zee").split()
LET = {chr(97 + i): LETTER_NAMES[i] for i in range(26)}
SUFFIX_OK = ("s", "es", "d", "ed", "ing", "n", "en", "er", "est", "ly")

# —— 词典音标（同音判定的唯一依据）——
_IPA: dict = {}
_VOICE = {"b": "P", "p": "P", "d": "T", "t": "T", "g": "K", "k": "K",
          "v": "F", "f": "F", "z": "S", "s": "S", "ʒ": "X", "ʃ": "X",
          "ʤ": "C", "ʧ": "C", "ɹ": "R", "ɻ": "R"}


def lexicon_paths(root: str, lex_dir: str | None = None) -> list:
    d = lex_dir or os.path.join(root, "AnkiDroid", "src", "main", "assets", "tts", "kokoro")
    return [os.path.join(d, n) for n in
            ("lexicon-extra.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt")]


def load_lexicon(paths: list) -> int:
    """只认词典里真实存在的读音；文件缺失就等于没有同音判定（不瞎猜）。"""
    for p in paths:
        if not os.path.exists(p):
            continue
        with open(p, encoding="utf-8", errors="ignore") as f:
            for line in f:
                parts = line.rstrip("\n").split(" ")
                if len(parts) < 2:
                    continue
                _IPA.setdefault(parts[0].lower(), " ".join(parts[1:]))
    return len(_IPA)


def _pkey(ipa: str) -> str:
    """粗粒度音标键：去重音/音节符，浊清对合并（b/p、d/t…），只判"同音"不判"准"。"""
    if not ipa:
        return ""
    s = re.sub(r"[ˈˌ.:]", " ", ipa)
    out = []
    for t in [x for x in s.split() if x]:
        out.extend(_VOICE.get(ch, ch) for ch in t)
    return "".join(out)


def pron_key(text: str) -> str:
    w = re.sub(r"[^a-z0-9' ]", "", (text or "").lower().replace("’", "'")).replace("'", "")
    w = " ".join(w.split())
    if not w:
        return ""
    if w in _IPA:
        return _pkey(_IPA[w])
    toks = w.split()
    if len(toks) > 1:
        keys = [_pkey(_IPA.get(t, "")) for t in toks]
        if all(keys):
            return "".join(keys)
    return ""


def norm(s: str) -> str:
    s = (s or "").lower().replace("’", "'")
    s = re.sub(r"[^a-z0-9' ]", " ", s)
    s = s.replace("'", "")
    return " ".join(s.split())


def flat(s: str) -> str:
    return re.sub(r"[^a-z0-9]", "", norm(s))


def br2am(s: str) -> str:
    """英式→美式拼写（colour/color、centre/center、-ise/-ize）。"""
    s = re.sub(r"ours\b", "ors", s)
    s = re.sub(r"our\b", "or", s)
    s = s.replace("centre", "center").replace("metre", "meter").replace("litre", "liter")
    s = re.sub(r"isation\b", "ization", s)
    s = re.sub(r"ise\b", "ize", s)
    return s.replace("grey", "gray")


def _lev(a: str, b: str, cap: int = 9) -> int:
    if abs(len(a) - len(b)) > cap:
        return cap
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def variants(tok: str) -> set:
    tok = norm(tok)
    out = {tok, br2am(tok), flat(tok), br2am(flat(tok))}
    rev = {v: k for k, v in NUM.items()}
    if tok in NUM:
        out.add(NUM[tok])
    if tok in rev:
        out.add(rev[tok])
    if tok in ORD:
        o = ORD[tok]
        suf = ("st" if o.endswith("1") and o != "11" else "nd" if o.endswith("2") and o != "12"
               else "rd" if o.endswith("3") and o != "13" else "th")
        out.add(o + suf)
    if tok in ABBR:
        out.add(ABBR[tok])
    if tok in LET:
        out.add(LET[tok])
    if tok.endswith(("st", "nd", "rd", "th")):
        out.add(re.sub(r"(st|nd|rd|th)$", "", tok))
    return {x for x in out if x}


def tok_match(ref: str, asr: str, allow_near: bool = True) -> str:
    """单个 token 比对：exact > homophone > near（"" 表示对不上）"""
    rv, av = variants(ref), variants(asr)
    rf = {flat(x) for x in rv}
    af = {flat(y) for y in av}
    if rf & af:
        return "exact"
    kr = {pron_key(x) for x in rv} - {""}
    ka = {pron_key(y) for y in av} - {""}
    if kr & ka:
        return "homophone"
    if not allow_near:
        return ""
    for x in rf:
        for y in af:
            if len(x) < 3 or len(y) < 3:
                continue
            n = max(len(x), len(y))
            if n >= 5 and _lev(x, y) <= 2 and abs(len(x) - len(y)) <= 2:
                return "near"
            if n <= 4 and _lev(x, y) <= 1:
                return "near"
    return ""


def _strip_art(t: str) -> str:
    return re.sub(r"^(a|an|the) ", "", t).strip()


_RANK = {"exact": 0, "homophone": 1, "near": 2}


def word_verdict(word: str, asr: str):
    """整词判定 → (verdict, detail)；verdict ∈ ok/inflection/trailing/drop/suspect"""
    a = norm(asr)
    if not a:
        return "drop", ""
    raw = norm(word.replace("_", " "))
    ref = _strip_art(raw)
    artoks = [t for t in _strip_art(a).replace(".", " ").replace("?", " ").split() if t]
    rtoks = [t for t in ref.split() if t]
    if not artoks or not rtoks:
        return "drop", ""

    if len(artoks) == 1:
        if len(rtoks) == 2 and rtoks[0] in TENS and rtoks[1] in NUM:
            n = str(TENS[rtoks[0]] + int(NUM[rtoks[1]]))
            if artoks[0].rstrip("stndrh") == n.rstrip("stndrh"):
                return "ok", "number"
        if len(rtoks) == 1 and rtoks[0] in NUM and artoks[0] == NUM[rtoks[0]]:
            return "ok", "number"
        if len(rtoks) == 1 and rtoks[0] in ORD:
            if re.sub(r"(st|nd|rd|th)$", "", artoks[0]) == ORD[rtoks[0]]:
                return "ok", "ordinal"

    # 单词条目：顺序必须是 精确/同音 → 多读音节（trailing）→ 相似度，
    # 否则 club→"clubby" 会被 Lev≤2 的"相似"放过去。
    if len(rtoks) == 1 and len(artoks) == 1:
        r, one = flat(rtoks[0]), flat(artoks[0])
        if tok_match(rtoks[0], artoks[0], allow_near=False):
            return "ok", ""
        if r and one != r and one.startswith(r):
            tail = one[len(r):]
            if tail in SUFFIX_OK:
                return "inflection", tail
            if len(tail) >= 2:   # "clubby"/"clubby 类"：真的多了一个音节
                return "trailing", tail
            # 只多一个字母（Skye/Goate/Bye）：多半是拼写差异，不是多读音节，留给人工
            return "suspect", tail

    used: list = [None] * len(artoks)
    poss_base, poss_ok = set(), set()
    # 所有格 / 's 先处理：ASR 几乎总会把它并进前一个词（mother's day → mothers day），
    # 若先让基础词按"相似"吃掉那个 token，'s 就永远对不上。
    for idx in range(len(rtoks) - 1):
        if rtoks[idx + 1] != "s":
            continue
        base = flat(rtoks[idx])
        for i, at in enumerate(artoks):
            if used[i]:
                continue
            fa = flat(at)
            if fa in (base + "s", base + "es") or (fa.endswith("s") and fa[:-1] == base):
                used[i] = "exact"
                poss_base.add(idx)
                poss_ok.add(idx + 1)
                break

    def best(t: str):
        cand = []
        for i, at in enumerate(artoks):
            if used[i]:
                continue
            m = tok_match(t, at)
            if m:
                cand.append((_RANK[m], i, m))
        return min(cand) if cand else None

    miss = []
    for idx, t in enumerate(rtoks):
        if idx in poss_base or idx in poss_ok:
            continue
        b = best(t)
        if b:
            used[b[1]] = b[2]
        else:
            miss.append(t)

    still = []
    for t in miss:  # 拆词：schoolbag → "school bag"
        for i in range(len(artoks) - 1):
            if used[i] or used[i + 1]:
                continue
            m = tok_match(t, artoks[i] + artoks[i + 1])
            if m:
                used[i] = used[i + 1] = m
                break
        else:
            still.append(t)

    if still:  # 合词：you_re → "youre"、a_m → "am"
        i = 0
        while i < len(rtoks):
            t = rtoks[i]
            if t in still and i + 1 < len(rtoks) and rtoks[i + 1] in still:
                joined = t + rtoks[i + 1]
                for k, at in enumerate(artoks):
                    if used[k]:
                        continue
                    m = tok_match(joined, at)
                    if m:
                        used[k] = m
                        still = [x for x in still if x not in (t, rtoks[i + 1])]
                        i += 2
                        break
                else:
                    i += 1
                continue
            i += 1

    if still and len(artoks) == 1 and len(rtoks) <= 2:
        # a_m → "AM"：冠词剥离把首词吃掉了，用整串再试
        if tok_match("".join(raw.split()), artoks[0]):
            return "ok", ""
    if not still:
        return "ok", ""

    # trailing：单词条目多读了音节（club→"clubby"），已知缺陷类型，必须先于"相似"判
    if len(rtoks) == 1 and len(artoks) == 1:
        r, one = flat(rtoks[0]), flat(artoks[0])
        if r and one != r and one.startswith(r):
            tail = one[len(r):]
            if tail in SUFFIX_OK:
                return "inflection", tail
            return "trailing", tail
    return "suspect", " ".join(still)


def _flat(s: str) -> str:
    return re.sub(r"[^a-z0-9]", "", norm(s))


def _dist(a: str, b: str) -> int:
    """小词的距离：只算 Levenshtein，长度差 >1 直接退出（这些词都很短）。"""
    if abs(len(a) - len(b)) > 1:
        return 9
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def _matched(t: str, pool: list) -> bool:
    if t in pool:
        return True
    return any(_dist(t, x) <= 1 and len(t) > 2 for x in pool)


def sent_verdict(ref: str, asr: str):
    """句子级判定。

    校准依据（2026-12-08，base.en + 20 条样本）：ASR 对连读句的失败集中在
    ①拼写变体（Mum→Mom、Miss Li→Miss Lee）②断词（schoolbag→school bag）
    ③个别同音错听（short→shot）。这三类不是资产缺陷，不能用来拦出包；
    真正要拦的是**内容词凭空消失**（运行时丢词）。
    所以：整串扁平化后的相似度 ≥0.90 直接 ok；否则只看"消失的内容词"，
    消失了才 drop（唯一 fail 判定），多词/换词降为 warn 级，留清单人工看。
    """
    r = norm(ref).split()
    a = norm(asr).split()
    if not a:
        return "drop", {"ref": r, "asr": a}
    fr, fa = _flat(ref), _flat(asr)
    if fr == fa:
        return "ok", {"ref": r, "asr": a}
    import difflib
    if difflib.SequenceMatcher(None, fr, fa).ratio() >= 0.90:
        return "ok", {"ref": r, "asr": a, "near": True}
    missing = [t for t in r if t not in STOPWORDS and not _matched(t, a)]
    extra = [t for t in a if t not in r and t not in STOPWORDS]
    if not missing and not extra:
        return "ok", {"ref": r, "asr": a}
    # 长内容词消失 = 真丢词；只剩短词/专名差异 = 听不清，不拦包
    lost = [t for t in missing if len(t) >= 4]
    if lost:
        return "drop", {"ref": r, "asr": a, "missing": missing, "extra": extra}
    if missing or extra:
        return "replace", {"ref": r, "asr": a, "missing": missing, "extra": extra}
    return "ok", {"ref": r, "asr": a}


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

def synth_sentence(kokoro_dir: str, text: str, voice: int, speed: float, out_wav: str,
                   lang: str = "us") -> bool:
    try:
        import sherpa_onnx
    except Exception:
        return False
    try:
        model = os.path.join(kokoro_dir, "model.int8.onnx")
        voices = os.path.join(kokoro_dir, "voices.bin")
        tokens = os.path.join(kokoro_dir, "tokens.txt")
        # sherpa-onnx >= 1.12 的 Kokoro 必须显式传 lexicon，否则整句直接 tokenize 失败
        # （报 "No lexicon available. Please provide --kokoro-lexicon"）。顺序与 App 一致：
        # extra → us → gb，先命中先生效。
        lex = [os.path.join(kokoro_dir, n) for n in
               ("lexicon-extra.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt")]
        lex = [x for x in lex if os.path.exists(x)]
        cfg = sherpa_onnx.OfflineTtsConfig(
            model=sherpa_onnx.OfflineTtsModelConfig(
                kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
                    model=model, voices=voices, tokens=tokens,
                    data_dir=os.path.join(kokoro_dir, "espeak-ng-data"),
                    dict_dir=os.path.join(kokoro_dir, ""),
                    lexicon=",".join(lex) if lex else None,
                    lang="en-gb" if str(lang).lower() == "uk" else "en-us",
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
    except Exception as e:
        import sys
        print(f"[asr] 句子合成失败：{type(e).__name__}: {e}", file=sys.stderr)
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
        voice: int = 3, speed: float = 0.9, lex_dir: str | None = None,
        from_cache: str | None = None, incremental: bool = False) -> dict:
    """from_cache=某份 l2_words_*.jsonl：复用已有听写文本，不重跑整库。

    incremental=True 时只重听「音频文件比缓存新」的词条（新增词、重生成的词），
    其余直接复用，合并后写出新缓存；缓存里记为 _pending 表示还需真跑 ASR。
    """
    if from_cache and os.path.exists(from_cache) and not incremental:
        if not _IPA:
            load_lexicon(lexicon_paths(root, lex_dir))
        rows, fails, warns = [], [], []
        for line in open(from_cache, encoding="utf-8"):
            if not line.strip():
                continue
            r = json.loads(line)
            v, detail = word_verdict(r["word"], r["asr"])
            rows.append({"word": r["word"], "asr": r["asr"], "verdict": v, "tail": detail})
            item = {"word": r["word"], "asr": r["asr"], "tail": detail}
            if v in ("trailing", "drop"):
                fails.append(dict(item, kind="asr_" + v))
            elif v == "suspect":
                warns.append(dict(item, kind="asr_suspect"))
        # 把重判结果落到新缓存，供 L4 与基线复用（否则 L4 读到的还是旧判定）
        cdir = cache_dir or os.path.join(tempfile.gettempdir(), "viki_gate_asr")
        os.makedirs(cdir, exist_ok=True)
        out_cache = os.path.join(cdir, f"l2_words_{lang}_regraded.jsonl")
        with open(out_cache, "w", encoding="utf-8") as f:
            for r in rows:
                f.write(json.dumps(r, ensure_ascii=False) + "\n")
        counts = {}
        for r in rows:
            counts[r["verdict"]] = counts.get(r["verdict"], 0) + 1
        status = "fail" if fails else ("warn" if warns else "ok")
        return {"level": "L3", "name": "听写", "status": status,
                "summary": f"words/{lang} 共 {len(rows)} 条（复用缓存重判）；"
                           + "、".join(f"{k} {v}" for k, v in sorted(counts.items())),
                "items": fails + warns,
                "meta": {"mode": "words", "lang": lang, "cache": out_cache,
                         "counts": counts, "lexicon": len(_IPA)}}

    # —— 增量模式：先按「文件 mtime vs 缓存 mtime」挑出必须重听的词条 ——
    _pending = None
    if from_cache and os.path.exists(from_cache) and incremental:
        if not _IPA:
            load_lexicon(lexicon_paths(root, lex_dir))
        # 判据用「音频字节数」而不是 mtime：git reset / 重新勾出会整体刷新 mtime，
        # 那样每次都会被判成"全都改过"，等于没有增量。
        hist = [json.loads(l) for l in open(from_cache, encoding="utf-8") if l.strip()]
        by_word = {}
        for r in hist:
            by_word.setdefault(r.get("word"), []).append(r)
        files = _collect_word_files(root, lang)
        if limit:
            files = files[:limit]
        rows, need = [], []
        for path in files:
            word = os.path.basename(path)[:-4].rsplit("-", 1)[0]
            size = os.path.getsize(path)
            pool = by_word.get(word) or []
            old_row = pool.pop(0) if pool else None
            known = old_row is not None and old_row.get("size") is not None
            same = old_row is not None and (old_row.get("size") == size if known else True)
            if same:
                rows.append({"word": word, "asr": old_row.get("asr", ""), "verdict": "", "tail": "",
                             "file": os.path.relpath(path, root), "size": size})
            else:
                need.append(path)
        _pending = need
        if not need:
            # 没有新音频：相当于纯重判
            for r in rows:
                v, detail = word_verdict(r["word"], r["asr"])
                r["verdict"], r["tail"] = v, detail
            fails = [dict(r, kind="asr_" + r["verdict"]) for r in rows if r["verdict"] in ("trailing", "drop")]
            warns = [dict(r, kind="asr_suspect") for r in rows if r["verdict"] == "suspect"]
            cdir = cache_dir or os.path.join(tempfile.gettempdir(), "viki_gate_asr")
            os.makedirs(cdir, exist_ok=True)
            out_cache = os.path.join(cdir, f"l2_words_{lang}_regraded.jsonl")
            with open(out_cache, "w", encoding="utf-8") as f:
                for r in rows:
                    f.write(json.dumps(r, ensure_ascii=False) + "\n")
            try:  # 原样回写 from_cache，把缓存升级成带 size/file 的版本
                if os.path.abspath(from_cache) != os.path.abspath(out_cache):
                    with open(from_cache, "w", encoding="utf-8") as f:
                        for r in rows:
                            f.write(json.dumps(r, ensure_ascii=False) + "\n")
            except Exception as e:
                print(f"[asr] 缓存回写失败（不影响本次判定）：{type(e).__name__}: {e}", file=sys.stderr)
            counts = {}
            for r in rows:
                counts[r["verdict"]] = counts.get(r["verdict"], 0) + 1
            status = "fail" if fails else ("warn" if warns else "ok")
            return {"level": "L3", "name": "听写", "status": status,
                    "summary": f"words/{lang} 共 {len(rows)} 条（缓存已覆盖，仅重判，0 条需重听）；"
                               + "、".join(f"{k} {v}" for k, v in sorted(counts.items())),
                    "items": fails + warns,
                    "meta": {"mode": "words", "lang": lang, "cache": out_cache, "counts": counts,
                             "lexicon": len(_IPA), "reheard": 0}}

    try:
        import faster_whisper  # noqa: F401
    except Exception as e:
        return {"level": "L3", "name": "听写", "status": "skip",
                "summary": f"缺 faster_whisper：{e}（装 requirements 后重跑；不允许静默放过）",
                "items": [], "meta": {"mode": mode}}

    if not _IPA:
        load_lexicon(lexicon_paths(root, lex_dir))

    cache_dir = cache_dir or os.path.join(tempfile.gettempdir(), "viki_gate_asr")
    os.makedirs(cache_dir, exist_ok=True)
    _init_model(model_name)

    # 增量分支在上面已经构造好「复用行」rows（全部历史词条）；这里绝不能再清空，
    # 否则判据、报告和缓存回写都只剩本次重听的几条 —— 2026-12-08 就因此把 1452 行的缓存写成 2 行。
    if incremental and from_cache:
        rows = list(rows)
        fails, warns = [], []
    else:
        rows, fails, warns = [], [], []

    if mode == "words":
        files = _collect_word_files(root, lang)
        if limit:
            files = files[:limit]
        if incremental and from_cache:
            files = list(_pending or [])
            for r in rows:
                v, detail = word_verdict(r["word"], r["asr"])
                r["verdict"], r["tail"] = v, detail
            fails = [dict(r, kind="asr_" + r["verdict"]) for r in rows if r["verdict"] in ("trailing", "drop")]
            warns = [dict(r, kind="asr_suspect") for r in rows if r["verdict"] == "suspect"]
        for path in files:
            word = os.path.basename(path)[:-4].rsplit("-", 1)[0]
            try:
                text = transcribe(path)
            except Exception as e:
                fails.append({"kind": "asr_error", "file": os.path.relpath(path, root), "err": str(e)})
                continue
            v, detail = word_verdict(word, text)
            rows.append({"word": word, "asr": text, "verdict": v, "tail": detail,
                         "file": os.path.relpath(path, root), "size": os.path.getsize(path)})
            if v in ("trailing", "drop"):
                fails.append({"kind": "asr_" + v, "word": word, "asr": text, "tail": detail,
                              "file": os.path.relpath(path, root)})
            elif v == "suspect":
                warns.append({"kind": "asr_suspect", "word": word, "asr": text, "tail": detail,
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
            ok = synth_sentence(kokoro_dir, sent, voice, speed, tmp, lang=lang)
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
            if v == "drop":
                fails.append({"kind": "sent_drop", "sentence": sent, "asr": text, "detail": detail})
            elif v != "ok":
                warns.append({"kind": "sent_" + v, "sentence": sent, "asr": text, "detail": detail})

    # 断点缓存
    cache = os.path.join(cache_dir, f"l2_{mode}_{lang}.jsonl")
    with open(cache, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")

    # 增量跑完后把结果回写到 from_cache 那份缓存：新行带 size，下次就能按"音频字节数"
    # 判断某个词到底有没有被重新生成，否则永远停在"按词名复用"的粗判上。
    if incremental and from_cache and os.path.abspath(from_cache) != os.path.abspath(cache):
        try:
            hist_n = sum(1 for l in open(from_cache, encoding="utf-8") if l.strip())
            if len(rows) < hist_n:
                # 行数变少说明只拿到了本批重听的行，写下去会把整库缓存毁掉
                raise RuntimeError(f"拒绝回写：新缓存 {len(rows)} 行 < 原缓存 {hist_n} 行")
            bak = from_cache + ".bak"
            shutil.copyfile(from_cache, bak)
            with open(from_cache, "w", encoding="utf-8") as f:
                for r in rows:
                    f.write(json.dumps(r, ensure_ascii=False) + "\n")
        except Exception as e:
            print(f"[asr] 缓存回写失败（不影响本次判定）：{type(e).__name__}: {e}", file=sys.stderr)

    counts = {}
    for r in rows:
        counts[r["verdict"]] = counts.get(r["verdict"], 0) + 1
    status = "fail" if fails else ("warn" if warns else "ok")
    return {
        "level": "L3",
        "name": "听写",
        "status": status,
        "summary": f"{mode}/{lang} 共 {len(rows)} 条"
                   + (f"（增量重听 {len(_pending or [])} 条）" if (incremental and from_cache) else "")
                   + "；" + "、".join(f"{k} {v}" for k, v in sorted(counts.items())),
        "items": fails + warns,
        "meta": {"mode": mode, "lang": lang, "cache": cache, "counts": counts,
                 "lexicon": len(_IPA)},
    }
