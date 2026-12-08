#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""OOV 自查：把「词 → 音素 token」这条链在门禁里走一遍。

事故背景（2026-12-08）：`be_interested_in` 重合成只剩 "be interested"，Kokoro 把
带主重音的 token `ˈɪn` 当 OOV 静默跳过，只打一行日志，音频照常写、大小也正常。

本模块两条判据，由 checks_static（L0）挂载：

1. `audio_oov_token`（fail）：按 Kokoro 的加载顺序（extra → us → gb）查每个词，
   把音素串按空格拆成 token，逐个查 tokens.txt。任何 token 不在表里，
   就等于「这个词会读出残次音频」。
2. `lexicon_lint`（fail）：扫 lexicon-extra.txt，音素字段里一个空格都没有的长串
   （如 `Lingling lˈɪŋɡəlɪŋ`）在 Kokoro 眼里是「一个 token」，必然 OOV，
   这类条目本身就得拆开。

短语按「逐词查表、再拼 token」处理，能逐词定位是哪个词丢了。

用法：
  python checks_oov.py --root C:\\Users\\robb\\viki\\anki-fork
"""
from __future__ import annotations

import argparse
import json
import os
import re
import sys

LEX_NAMES = ("lexicon-extra.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt")
TOKENS_NAME = "tokens.txt"


def kk_dir(root: str) -> str:
    return os.path.join(root, "AnkiDroid", "src", "main", "assets", "tts", "kokoro")


def load_tokens(kk: str) -> set[str]:
    out = set()
    with open(os.path.join(kk, TOKENS_NAME), encoding="utf-8", errors="ignore") as f:
        for line in f:
            parts = line.split()
            if parts:
                out.add(parts[0])
    return out


def load_lexicon(kk: str) -> dict[str, str]:
    """extra 优先，其后 us、gb（与 App 的加载顺序一致，先命中先用）。"""
    lex: dict[str, str] = {}
    for name in LEX_NAMES:
        path = os.path.join(kk, name)
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8", errors="ignore") as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith("#"):
                    continue
                parts = line.split()
                if len(parts) < 2:
                    continue
                lex.setdefault(parts[0], " ".join(parts[1:]))
    return lex


def respace(phon: str, tokens: set[str]) -> str:
    """把黏成一坨的音素串按 tokens.txt 做最长匹配重新加空格。拆不动就原样返回。"""
    if " " in phon:
        return phon
    out, i = [], 0
    while i < len(phon):
        for L in range(min(len(phon) - i, 6), 0, -1):
            cand = phon[i:i + L]
            if cand in tokens:
                out.append(cand)
                i += L
                break
        else:
            return phon
    return " ".join(out)


def _units(word: str) -> list[str]:
    raw = (word or "").strip()
    parts = [p for p in re.split(r"[\s\-]+", raw) if p]
    return parts or [raw]


def _keys(word: str) -> list[str]:
    w = (word or "").strip()
    bare = re.sub(r"[.,!?]+$", "", w).strip()
    cands = [w, w.lower(), w.replace("’", "'").lower(), bare, bare.lower()]
    seen: list[str] = []
    for c in cands:
        if c and c not in seen:
            seen.append(c)
    return seen


def check_oov_tokens(root: str, words: list[tuple[str, dict]]) -> tuple[list[dict], list[dict]]:
    kk = kk_dir(root)
    if not os.path.isdir(kk):
        return [], [{"kind": "oov_skip", "detail": f"no kokoro dir: {kk}"}]
    tokens = load_tokens(kk)
    lex = load_lexicon(kk)
    fails, notes = [], []
    no_lex = 0
    for code, w in words:
        word = w.get("word") or ""
        for unit in _units(word):
            key = next((k for k in _keys(unit) if k in lex), None)
            if key is None:
                no_lex += 1
                continue
            phon = lex[key]
            missing = [t for t in phon.split() if t not in tokens]
            if missing:
                fails.append({"kind": "audio_oov_token", "book": code, "word": word, "unit": unit,
                              "lexicon_key": key, "phonemes": phon, "missing_tokens": missing,
                              "detail": "该 token 不在 tokens.txt，合成时会整词静默丢弃（音频照常生成）"})
    if no_lex:
        notes.append({"kind": "oov_note", "detail": f"{no_lex} 个词/片段不在 lexicon，按 espeak 兜底"})
    return fails, notes


def check_lexicon_lint(root: str) -> tuple[list[dict], list[dict]]:
    """extra 里音素字段没有空格的长串 = 单个巨 token = 必然 OOV。"""
    kk = kk_dir(root)
    path = os.path.join(kk, "lexicon-extra.txt")
    if not os.path.exists(path):
        return [], []
    tokens = load_tokens(kk)
    fails = []
    with open(path, encoding="utf-8", errors="ignore") as f:
        for i, line in enumerate(f, 1):
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split()
            if len(parts) != 2:
                continue
            phon = parts[1]
            if " " in phon or len(phon) <= 3 or phon in tokens:
                continue
            fixed = respace(phon, tokens)
            fails.append({"kind": "lexicon_lint", "line": i, "word": parts[0], "phonemes": phon,
                          "suggest": fixed,
                          "detail": "音素字段没空格，Kokoro 当成一个 token → OOV 整词丢失"})
    return fails, []


def run(root: str, words: list[tuple[str, dict]]) -> dict:
    f1, n1 = check_oov_tokens(root, words)
    f2, _ = check_lexicon_lint(root)
    fails, notes = f1 + f2, n1
    return {
        "status": "fail" if fails else "ok",
        "fails": fails,
        "notes": notes,
        "summary": f"OOV token fail {len(f1)}，lexicon 粘连 fail {len(f2)}，备注 {len(notes)}",
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    ap.add_argument("--out", default="")
    a = ap.parse_args()
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import checks_static

    words, _ = checks_static.load_books(a.root)
    res = run(a.root, [(c, w) for c, w in words if not c.startswith("__broken__")])
    print(res["summary"])
    for it in res["fails"][:20]:
        print(" ", json.dumps(it, ensure_ascii=False))
    if a.out:
        with open(a.out, "w", encoding="utf-8") as fh:
            json.dump(res, fh, ensure_ascii=False, indent=1)
    return 1 if res["status"] == "fail" else 0


if __name__ == "__main__":
    raise SystemExit(main())
