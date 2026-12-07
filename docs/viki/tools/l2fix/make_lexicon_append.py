#!/usr/bin/env python3
"""给 lexicon-extra.txt **增量**补词：只算真缺的，只追加不重写。

为什么不是 `make_lexicon_extra.py`：那个脚本按语料整份重生成，会把人工核过的老条目
一起重算，音素可能变；SOP 第 8 步要求「条数只增不减」，所以这里做追加式补丁。

语料口径与闸门一致（见 `checks_lexicon.py`）：`example_en / collocation / confusable / form`
四字段的英文部分，按 `[A-Za-z][A-Za-z']*` 切词。查三份词典（extra→us→gb）都没有的，
用 misaki（Kokoro 官方 G2P，espeak 兜底）算音素，并校验音素字符全在 `tokens.txt` 里。

用法：
  python make_lexicon_append.py --wordbank <dir> --kokoro-dir <dir> [--out <file>] [--dry-run]
"""
from __future__ import annotations

import argparse
import glob
import json
import os
import re

TOKEN = re.compile(r"[A-Za-z][A-Za-z']*")
LEX = ("lexicon-extra.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt")


def read_lex(path: str) -> dict[str, str]:
    out = {}
    if not os.path.exists(path):
        return out
    with open(path, encoding="utf-8", errors="ignore") as f:
        for line in f:
            parts = line.rstrip("\n").split(" ")
            if len(parts) >= 2 and parts[0] and not parts[0].startswith("#"):
                out[parts[0].lower()] = " ".join(parts[1:])
    return out


def corpus_tokens(wordbank: str) -> dict[str, int]:
    seen: dict[str, int] = {}
    for path in sorted(glob.glob(os.path.join(wordbank, "*.json"))):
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
                for fld in ("example_en", "collocation", "confusable", "form"):
                    for line in str(w.get(fld) or "").split("\n"):
                        en = line.split("::")[0]
                        for m in TOKEN.finditer(en):
                            t = m.group(0).lower()
                            seen[t] = seen.get(t, 0) + 1
    return seen


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wordbank", required=True)
    ap.add_argument("--kokoro-dir", required=True)
    ap.add_argument("--out", default=None, help="默认直接改 kokoro-dir/lexicon-extra.txt")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()

    extra_path = os.path.join(a.kokoro_dir, LEX[0])
    out_path = a.out or extra_path
    us = read_lex(os.path.join(a.kokoro_dir, LEX[1]))
    gb = read_lex(os.path.join(a.kokoro_dir, LEX[2]))
    extra = read_lex(extra_path)
    vocab = {l.rsplit(" ", 1)[0] for l in open(os.path.join(a.kokoro_dir, "tokens.txt"),
                                              encoding="utf-8").read().split("\n") if l.strip()}

    toks = corpus_tokens(a.wordbank)
    # 词尾所有格的撇号不算词形（others' / days' 实际读的是 others / days）
    oov = sorted({t.rstrip("'") for t in toks if t.rstrip("'") not in us and t.rstrip("'") not in gb
                  and t.rstrip("'") not in extra})
    print(f"语料词 {len(toks)}；三词典外 {len(oov)}")

    from misaki import espeak  # 延迟导入
    import types

    # 用 misaki 的 espeak 兜底链（库和 espeak-ng-data 由 espeakng-loader 自带）。
    # 不装 spacy 模型：本脚本只处理单词，用不上按词性消歧，省 12MB 模型和一次联网。
    g2p = espeak.EspeakFallback(british=False)

    added, skipped = {}, []
    for w in oov:
        if not re.fullmatch(r"[a-z][a-z']*[a-z]", w):
            skipped.append((w, "非纯字母"))
            continue
        try:
            phones, _ = g2p(types.SimpleNamespace(text=w))
        except Exception as e:  # noqa: BLE001
            skipped.append((w, f"err {e}"))
            continue
        phones = (phones or "").strip()
        if not phones:
            skipped.append((w, "empty"))
            continue
        bad = sorted({c for c in phones if c != " " and c not in vocab})
        if bad:
            skipped.append((w, "symbol " + "".join(bad)))
            continue
        added[w] = " ".join(phones.split())

    print(f"生成 {len(added)} 条；跳过 {len(skipped)}")
    for w, why in skipped[:15]:
        print(f"  skip {w!r}: {why}")

    if not a.dry_run and added:
        lines = [f"{w} {ph}\n" for w, ph in sorted(added.items())]
        with open(out_path, "a", encoding="utf-8") as f:
            if os.path.exists(out_path):
                f.seek(0, os.SEEK_END)
                if f.tell() > 0:
                    pass
            f.writelines(lines)
        print(f"已追加 {len(lines)} 行 -> {out_path}")
    total = read_lex(out_path)
    print(f"lexicon-extra 现有 {len(total)} 条")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
