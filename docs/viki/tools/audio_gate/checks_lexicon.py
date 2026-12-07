"""L2 词典覆盖闸门：专治「句子中间丢词」，纯静态、不需要合成。

机理（见 `SOP_词库补充与扩充.md` 第 8 步）：App 的整句朗读走 sherpa-onnx + Kokoro，
**文本先查词典**；词典里查不到的词不会回落 espeak-ng，而是**直接跳过**。
于是 `She wants to become a doctor.` 读成 `She to become a doctor.`，时长只短几十毫秒，
人耳极易当成"读快了"——这就是历史上反复打补丁的那一类。

做法：把词库里所有会进朗读的英文文本抽出来切词，逐个查三份词典
（lexicon-extra → lexicon-us-en → lexicon-gb-en，与 App 加载顺序一致），
查不到就是在运行时必然丢词。**能静态算出来的事，不要留到用户耳朵里去发现。**

分类：
  oov              词根也不在词典（真 OOV，必丢）
  inflection_missing  词根在、但这个变形不在（如 basketballs）——同样会丢
  bad_morphology   词根是情态动词/不可变形，却挂着 -s/-ed/-ing（如 coulded），内容本身错
"""
from __future__ import annotations

import glob
import json
import os
import re

LEX_NAMES = ["lexicon-extra.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt"]
TOKEN = re.compile(r"[A-Za-z][A-Za-z']*")
SUFFIXES = ["'s", "es", "ed", "ing", "s"]
MODALS = {"could", "should", "would", "must", "may", "might", "shall", "ought"}
UNCOUNTABLE = {"information", "equipment", "homework", "housework", "music", "advice", "news",
               "furniture", "weather", "money", "bread", "water", "rice"}


def _strip_suffix(tok: str):
    for suf in SUFFIXES:
        if tok.endswith(suf) and len(tok) - len(suf) >= 3:
            return tok[: -len(suf)], suf
    return None, None


def load_lexicon(lex_dir: str):
    """返回 (entries_set, status, msg)。LFS 指针文件不算读到了。"""
    entries, seen_any, lfs = set(), False, []
    for name in LEX_NAMES:
        path = os.path.join(lex_dir, name)
        if not os.path.exists(path):
            continue
        first = open(path, encoding="utf-8", errors="ignore").readline()
        if first.startswith("version https://git-lfs"):
            lfs.append(name)
            continue
        seen_any = True
        for line in open(path, encoding="utf-8", errors="ignore"):
            w = line.split(" ")[0].strip().lower()
            if w and not w.startswith("#"):
                entries.add(w)
    if not seen_any:
        return None, "skip", f"词典不可用：{lex_dir} 下没有真文件" + (f"（LFS 指针：{lfs}）" if lfs else "")
    return entries, "ok", f"词典 {len(entries)} 条" + (f"（LFS 指针未展开：{lfs}）" if lfs else "")


def _texts(root: str):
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
                word = w.get("word") or ""
                for fld in ("example_en", "collocation", "confusable", "form"):
                    raw = w.get(fld) or ""
                    for line in str(raw).split("\n"):
                        en = line.split("::")[0]
                        if TOKEN.search(en):
                            out.append((code, word, fld, en))
    return out


def run(root: str, lex_dir: str | None = None) -> dict:
    lex_dir = lex_dir or os.path.join(root, "AnkiDroid", "src", "main", "assets", "tts", "kokoro")
    entries, st, msg = load_lexicon(lex_dir)
    if entries is None:
        return {"level": "L2", "name": "词典覆盖", "status": st, "summary": msg,
                "items": [], "meta": {}}

    texts = _texts(root)
    items, tokens = [], 0
    for code, word, fld, en in texts:
        for m in TOKEN.finditer(en):
            tok = m.group(0)
            # 所有格 / 缩写尾撇号不是词的一部分：others' 读的是 others，days' 读的是 days
            low = tok.lower().strip("'’")
            if not low:
                continue
            tokens += 1
            base_tok = low[:-2] if low.endswith("'s") else low
            if base_tok in entries or low in entries:
                continue
            stem, suf = _strip_suffix(base_tok)
            stem_y = None
            if stem and stem.endswith("i"):
                stem_y = stem[:-1] + "y"          # worries → worry、communities → community
            if suf and stem in MODALS:
                kind = "bad_morphology"      # coulds / coulded / coulding
            elif suf and stem in UNCOUNTABLE:
                kind = "bad_morphology"
            elif stem and (stem in entries or (stem_y and stem_y in entries)):
                kind = "inflection_missing"
            else:
                kind = "oov"
            items.append({"kind": kind, "book": code, "word": word, "field": fld,
                          "token": tok, "stem": stem or "", "suffix": suf or "",
                          "sentence": en[:80]})

    uniq = {}
    for it in items:
        key = (it["kind"], it["token"].lower())
        if key not in uniq:
            uniq[key] = dict(it, hits=1, words=[it["word"]])
        else:
            uniq[key]["hits"] += 1
            if it["word"] not in uniq[key]["words"]:
                uniq[key]["words"].append(it["word"])
    listed = sorted(uniq.values(), key=lambda x: (x["kind"] != "bad_morphology", -x["hits"]))

    by_kind = {}
    for it in listed:
        by_kind[it["kind"]] = by_kind.get(it["kind"], 0) + 1

    status = "fail" if listed else "ok"
    return {
        "level": "L2",
        "name": "词典覆盖（丢词闸门）",
        "status": status,
        "summary": (f"{msg}；扫描 {len(texts)} 行文本 / {tokens} 个词；"
                    + (f"命中 {len(listed)} 个不可读词（" + "、".join(f"{k} {v}" for k, v in sorted(by_kind.items())) + "）"
                       if listed else "全部可读")),
        "items": listed,
        "meta": {"tokens": tokens, "texts": len(texts)},
    }
