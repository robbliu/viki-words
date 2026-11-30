#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""补齐 wordbank 里缺失的 ipa_us（美式音标）。

策略（按优先级）：
1. 单词：查有道 jsonapi 的 usphone（与已有 1055 条同源，风格一致），包裹成 "/.../"。
2. 短语：按 token 逐词取（先查同库已有单词条目，其次有道，最后 CMU），用空格连接，保留原标点。
3. 全部失败时留空并记入日志，不编造。

写入字段：ipa_us、ipa_us_source（youdao / composed / cmu），不动 ipa_source（英式来源）。
"""
import glob
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WB = os.path.join(ROOT, "wordbank")
LOG = os.path.join(ROOT, "docs/wordbank/ipa_us_fill.log")

TOKEN = re.compile(r"[A-Za-z][A-Za-z'-]*")

_cache = {}


def fetch_usphone(word):
    """有道 usphone，返回不带斜杠的音标串；查不到返回 None。"""
    key = word.lower()
    if key in _cache:
        return _cache[key]
    url = "https://dict.youdao.com/jsonapi?q=" + urllib.parse.quote(word)
    val = None
    for _ in range(3):
        try:
            with urllib.request.urlopen(url, timeout=15) as r:
                d = json.loads(r.read().decode("utf-8"))
            w = d["ec"]["word"][0]
            val = (w.get("usphone") or "").strip() or None
            break
        except Exception:
            time.sleep(0.6)
    _cache[key] = val
    return val


def cmu_ipa(word):
    try:
        from eng_to_ipa.transcribe import convert
    except Exception:
        return None
    try:
        out = convert(word).strip()
    except Exception:
        return None
    if not out or "*" in out:
        return None
    return out


def main():
    books = [
        p for p in sorted(glob.glob(os.path.join(WB, "*.json")))
        if not os.path.basename(p).startswith("_")
        and not p.endswith("registry.json")
        and not p.endswith("schema.json")
    ]
    # 先收集全库已有的美式音标（单词级），供短语复用
    known = {}
    entries = []
    data = {}
    for p in books:
        d = json.load(open(p, encoding="utf-8"))
        if "units" not in d:
            continue
        data[p] = d
        for u in d["units"]:
            for w in u["words"]:
                entries.append((p, w))
                if w.get("ipa_us") and len(TOKEN.findall(w["word"])) == 1:
                    known[w["word"].lower()] = w["ipa_us"].strip("/")

    log = []
    filled = {"youdao": 0, "composed": 0, "cmu": 0, "fail": 0}
    for p, w in entries:
        if w.get("ipa_us"):
            continue
        word = w["word"]
        toks = TOKEN.findall(word)
        if not toks:
            w["ipa_us_source"] = "skip"
            continue

        if len(toks) == 1:
            phone = fetch_usphone(toks[0])
            src = "youdao"
            if not phone:
                phone, src = cmu_ipa(toks[0]), "cmu"
            if phone:
                w["ipa_us"] = f"/{phone.strip('/')}/"
                w["ipa_us_source"] = src
                filled[src] += 1
            else:
                filled["fail"] += 1
                log.append(f"MISS\t{word}")
            continue

        parts = []
        for t in toks:
            low = t.lower()
            if low in known:
                parts.append(known[low].strip("/"))
                continue
            phone = fetch_usphone(t)
            if phone:
                known[low] = phone
                parts.append(phone)
                continue
            phone = cmu_ipa(t)
            if phone:
                parts.append(phone)
                continue
            parts = None
            break
        if parts:
            w["ipa_us"] = "/" + " ".join(parts).strip() + "/"
            w["ipa_us_source"] = "composed"
            filled["composed"] += 1
        else:
            filled["fail"] += 1
            log.append(f"MISS\t{word}")

    for p, d in data.items():
        out = json.dumps(d, ensure_ascii=False, indent=2)
        open(p, "w", encoding="utf-8").write(out + "\n")

    os.makedirs(os.path.dirname(LOG), exist_ok=True)
    with open(LOG, "w", encoding="utf-8") as f:
        f.write("\n".join(log) + "\n")
    print("补齐", filled)
    total = sum(1 for _, w in entries if w.get("ipa_us"))
    print(f"ipa_us 覆盖 {total}/{len(entries)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
