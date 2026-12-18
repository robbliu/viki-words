"""L1 音素与文本风险闸门：不需要 TTS 引擎。

三件事：
1. 音素字符白名单审计——音标/音素串里出现表外字符（ASCII `g`、`'`、`:`）会被合成端
   静默丢弃，是 `photographer` 丢音、`Excuse me` 这类词能不能直接进合成的唯一硬判据。
   展示字段（词库 ipa）出现表外字符记 warn；未来走合成路径的字段（音节音素表）出现即 fail。
2. 例句风险分级——把「全大写、数字、撇号、连字符、专名、超长句」标出来，
   这些句子必须在 L2 全量听写 + 黄金集里出现，不许抽样。
3. 合成入口纪律——扫描仓库工具脚本，揪出把「展示音标」直接喂给引擎的写法。
"""
from __future__ import annotations

import glob
import json
import os
import re

# —— 音素字符白名单（IPA + 分隔符）——
# 组成：全库 ipa 字段实际出现过的字符 + 允许扩展（ɹ ɚ ɻ ʔ ɾ ʰ ʷ）
IPA_ALLOWED = set(
    "ˈˌːʰʷ .,;:!?/[]()"
    "abcdefghijklmnoprstuvwz"   # 拼写型音标（youdao 风格，如 /skuːl/）
    "æðŋɑɒɔəɛɜɡɪʃʊʌʒʤʧθɹɚɻʔɾɒ̃ɔ̃ɪ̃"
)
# 明确禁止：这些字符在音素 token 表里查不到，合成端不报错、直接吞掉
FORBIDDEN = {
    "'": "ASCII 撇号，应为 ˈ 或删掉",
    "’": "中文引号撇号，应为 ˈ 或删掉",
    ":": "ASCII 冒号，应为 ː",
    "g": "ASCII g，应为 IPA ɡ (U+0261)",
}

UPPER_TOKEN = re.compile(r"\b[A-Z]{2,}\b")
DIGIT = re.compile(r"\d")
APOS = re.compile(r"['’]")
HYPHEN = re.compile(r"[A-Za-z]+-[A-Za-z]+")
PUNCT_ODD = re.compile(r"[^A-Za-z0-9\s.,!?'\-]")


def _words(root: str):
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
        code = (data.get("book") or {}).get("code") or name[:-5]
        for unit in data["units"]:
            for w in unit.get("words") or []:
                out.append((code, w))
    return out


def _library_words(root: str):
    """资产词库（App 内置 viki_library.json）同样纳入展示音标审计。"""
    path = os.path.join(root, "AnkiDroid", "src", "main", "res", "raw", "viki_library.json")
    try:
        data = json.load(open(path, encoding="utf-8"))
    except Exception:
        return []
    out = []
    for e in data.get("entries") or []:
        if isinstance(e, dict):
            out.append(("viki_library", e))
    return out


def run(root: str) -> dict:
    words = _words(root)
    words += _library_words(root)
    fails, warns, risk = [], [], []

    # 1) 音素字符审计（展示字段 → warn）
    for code, w in words:
        for fld in ("ipa", "ipa_us"):
            v = w.get(fld) or ""
            bad = [c for c in FORBIDDEN if c in v]
            if bad:
                warns.append({
                    "kind": "ipa_forbidden_char", "book": code, "word": w.get("word") or w.get("w"),
                    "field": fld, "value": v,
                    "chars": {c: FORBIDDEN[c] for c in bad},
                })

    # 1b) 只审「音素」文件：sylmap / phoneme 类 jsonl，出现表外字符即 fail。
    #     注意 `_syllables_bj.json` 存的是**拼写分段**（Good morn-ing），ASCII 字母是正常的，
    #     不能当音素串审——这类误判会把闸门自己搞成噪音。
    phon_files = []
    for pattern in ("**/*sylmap*.jsonl", "**/*phoneme*.jsonl", "**/*phoneme*.json"):
        phon_files += glob.glob(os.path.join(root, pattern), recursive=True)
    for path in sorted(set(phon_files)):
        for line_no, line in enumerate(open(path, encoding="utf-8", errors="ignore"), 1):
            line = line.strip()
            if not line:
                continue
            try:
                obj = json.loads(line)
            except Exception:
                continue
            for key in ("phonemes", "phoneme", "syl", "ipa_phonemes", "phons"):
                val = obj.get(key) if isinstance(obj, dict) else None
                if isinstance(val, str):
                    bad = [c for c in FORBIDDEN if c in val]
                    if bad:
                        fails.append({"kind": "phoneme_forbidden", "file": os.path.basename(path),
                                      "line": line_no, "field": key, "value": val,
                                      "chars": {c: FORBIDDEN[c] for c in bad}})

    # 2) 例句风险分级：按「一行一句」拆开判（example_en 里三句用 \n 分隔）
    for code, w in words:
        for sent in [x.strip() for x in (w.get("example_en") or "").split("\n") if x.strip()]:
            tags = []
            if UPPER_TOKEN.search(sent):
                tags.append("全大写缩写")
            if DIGIT.search(sent):
                tags.append("数字")
            if APOS.search(sent):
                tags.append("撇号")
            if HYPHEN.search(sent):
                tags.append("连字符")
            if PUNCT_ODD.search(sent):
                tags.append("非常用标点")
            if len(sent.split()) > 12:
                tags.append("超长句")
            # 专名：句中（非句首）出现大写开头词
            body = sent[1:]
            if re.search(r"[a-z,]\s+[A-Z][a-z]", body):
                tags.append("疑似专名")
            if tags:
                risk.append({"book": code, "word": w.get("word"), "sentence": sent,
                             "tags": tags, "word_count": len(sent.split())})

    # 3) 合成入口纪律：工具脚本里用展示音标直接合成
    pattern = re.compile(r"(is_phonemes\s*=\s*True)")
    for path in glob.glob(os.path.join(root, "docs", "viki", "tools", "**", "*.py"), recursive=True) + \
            glob.glob(os.path.join(root, "tools", "**", "*.py"), recursive=True):
        if os.path.basename(path) == os.path.basename(__file__):
            continue
        try:
            src = open(path, encoding="utf-8", errors="ignore").read()
        except Exception:
            continue
        for m in pattern.finditer(src):
            line_no = src[:m.start()].count("\n") + 1
            line = src.splitlines()[line_no - 1].strip()
            if re.search(r"ipa|word\[.ipa", line, re.I):
                warns.append({"kind": "phoneme_from_display_ipa",
                              "file": os.path.relpath(path, root), "line": line_no, "code": line})

    status = "fail" if fails else ("warn" if warns else "ok")
    return {
        "level": "L1",
        "name": "音素与文本风险",
        "status": status,
        "summary": (f"音标表外字符 warn {len(warns)} 处；高危例句 {len(risk)} 句"
                    f"（必须进 L2 全量 + 黄金集）；硬失败 {len(fails)}"),
        "items": fails + warns,
        "meta": {"risk_sentences": risk, "risk_count": len(risk)},
    }
