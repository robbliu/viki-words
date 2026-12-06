"""生成 Kokoro TTS 的补丁词典 lexicon-extra.txt。

背景：sherpa-onnx 的 Kokoro 分词只认词典，查不到的词**不回落 espeak，而是静默跳过**，
真机表现就是整词被吞（"She wants to become a doctor." 读成 "She to become a doctor."）。

lexicon-us-en.txt 缺 wants / wanted / oranges 这类变形，lexicon-gb-en.txt 收录较多，
但两份都有的覆盖率仍不全：全库 7599 个英文词里有 1350 个两份都查不到（TV / Cities /
Baicizhan / 音节切块 Af、Ame 等）。本脚本用 misaki（Kokoro 官方 G2P，符号集与 tokens.txt
一致）给这些词算音素，产出补丁词典，App 里排在两份官方词典之前加载。

用法（需要 misaki[en]，首次会自动装 spacy en_core_web_sm）：
    python -m venv venv && venv/bin/pip install "misaki[en]"
    venv/bin/python tools/tts/make_lexicon_extra.py \
        --model-dir /path/to/kokoro-int8-multi-lang-v1_0 \
        --corpus-words corpus_words.txt \
        --out AnkiDroid/src/main/assets/tts/kokoro/lexicon-extra.txt

corpus_words.txt：把词库 notes.flds 按 \\x1f 和换行拆开，丢掉含中文的行，再按
[\\s\\-—–/]+ 切块、取 [A-Za-z][A-Za-z']* 去重得到（音节字段的 be-come 会被拆成 be / come）。
"""

from __future__ import annotations

import argparse
import pathlib


def load_lexicon_words(path: pathlib.Path) -> set[str]:
    words: set[str] = set()
    with path.open(encoding="utf-8") as f:
        for line in f:
            parts = line.strip().split(" ")
            if len(parts) >= 2:
                words.add(parts[0])
    return words


def load_vocab(path: pathlib.Path) -> set[str]:
    return {line.rsplit(" ", 1)[0] for line in path.read_text(encoding="utf-8").split("\n") if line.strip()}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--model-dir", required=True, type=pathlib.Path)
    ap.add_argument("--corpus-words", required=True, type=pathlib.Path)
    ap.add_argument("--out", required=True, type=pathlib.Path)
    a = ap.parse_args()

    from misaki import en, espeak  # 延迟导入，避免没装依赖时脚本一进来就炸

    us = load_lexicon_words(a.model_dir / "lexicon-us-en.txt")
    gb = load_lexicon_words(a.model_dir / "lexicon-gb-en.txt")
    vocab = load_vocab(a.model_dir / "tokens.txt")

    words = [w.strip().lower() for w in a.corpus_words.read_text(encoding="utf-8").split("\n") if w.strip()]
    oov = sorted({w for w in words if w not in us and w not in gb})
    print(f"corpus={len(words)} unique oov={len(oov)}")

    g2p = en.G2P(trf=False, british=False, fallback=espeak.EspeakFallback(british=False))
    entries: list[tuple[str, str]] = []
    skipped: list[tuple[str, str]] = []
    for w in oov:
        try:
            phones, _ = g2p(w)
        except Exception as e:  # noqa: BLE001 个别脏词直接跳过，不阻断整体
            skipped.append((w, f"err {e}"))
            continue
        phones = phones.strip()
        if not phones:
            skipped.append((w, "empty"))
            continue
        bad = sorted({c for c in phones if c != " " and c not in vocab})
        if bad:
            skipped.append((w, "symbol " + "".join(bad)))
            continue
        entries.append((w, " ".join(phones.replace(" ", ""))))

    # 词典里的键全是小写，sherpa 查询前也会转小写，所以这里统一写小写
    a.out.write_text("".join(f"{w} {ph}\n" for w, ph in entries), encoding="utf-8")
    print(f"written={len(entries)} skipped={len(skipped)} -> {a.out}")
    for w, why in skipped[:20]:
        print(f"  skip {w!r}: {why}")


if __name__ == "__main__":
    main()
