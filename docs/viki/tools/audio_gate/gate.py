#!/usr/bin/env python3
"""Viki Words 音频闸门统一入口。

设计原则：**fail-closed**。—— 宁可拦住出包，不许静默放过。
任何一层 status=fail，退出码 1；任何一层因为缺依赖 status=skip，退出码 2（也算没通关）。

用法：
  python3 gate.py                        # 默认 L0~L4 全跑（整词听写；句子级需 --kokoro-dir）
  python3 gate.py --levels L0,L1,L2      # 只跑静态三层（不需要引擎，几秒钟）
  python3 gate.py --levels L3 --mode words   # 整词听写（需 faster_whisper）
  python3 gate.py --levels all --kokoro-dir <dir> --mode sentences  # 句子级听写 + 黄金集
  python3 gate.py --update-golden        # 建立/刷新 L3 基准（只在"确认全过"之后做）

产物：
  <out>/gate_report.md   人看
  <out>/gate_result.json 机读（CI / 出包脚本用）
"""
from __future__ import annotations

import argparse
import datetime
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import checks_static  # noqa: E402
import checks_phoneme  # noqa: E402
import checks_lexicon  # noqa: E402
import checks_asr  # noqa: E402

GOLDEN_PATH = os.path.join(HERE, "golden.json")
BASELINE_PATH = os.path.join(HERE, "golden_baseline.json")


def default_root() -> str:
    # audio_gate -> tools -> viki -> docs -> repo
    return os.path.abspath(os.path.join(HERE, "..", "..", "..", ".."))


def _golden_key(word: str) -> str:
    """黄金集词条 ↔ 听写结果的对齐键：大小写、下划线/空格、首尾标点都不算差别。"""
    k = (word or "").lower().replace("_", " ")
    k = re.sub(r"[^a-z0-9 ]", " ", k)
    return " ".join(k.split())


def level_golden(root: str, l2_result: dict) -> dict:
    """L4 黄金集回归：拿 L3 听写的结果与上次基线比，任何一条从 ok 变坏就是回归。"""
    if not os.path.exists(GOLDEN_PATH):
        return {"level": "L4", "name": "黄金集回归", "status": "skip",
                "summary": "缺 golden.json", "items": []}
    golden = json.load(open(GOLDEN_PATH, encoding="utf-8"))
    if l2_result.get("status") == "skip":
        return {"level": "L4", "name": "黄金集回归", "status": "skip",
                "summary": "L3 听写未跑通，黄金集无从比对", "items": []}
    cache = (l2_result.get("meta") or {}).get("cache")
    rows = []
    if cache and os.path.exists(cache):
        rows = [json.loads(l) for l in open(cache, encoding="utf-8") if l.strip()]
    index = {_golden_key(r.get("word")): r for r in rows}
    baseline = json.load(open(BASELINE_PATH, encoding="utf-8")) if os.path.exists(BASELINE_PATH) else None

    fails, cur = [], {}
    for item in golden.get("items", []):
        key = _golden_key(item.get("word"))
        row = index.get(key)
        if not row:
            fails.append({"kind": "golden_missing", "word": item.get("word")})
            continue
        cur[key] = {"verdict": row.get("verdict"), "asr": row.get("asr")}
        # suspect 是 L3 的 warn 级（弱模型对孤立短词的固有噪声），黄金集只拦 drop/trailing
        if row.get("verdict") not in ("ok", "inflection", "suspect"):
            fails.append({"kind": "golden_verdict", "word": item.get("word"),
                          "verdict": row.get("verdict"), "asr": row.get("asr")})
        if baseline and key in baseline:
            if baseline[key].get("asr") != row.get("asr") and row.get("verdict") != "ok":
                fails.append({"kind": "golden_regression", "word": item.get("word"),
                              "before": baseline[key].get("asr"), "now": row.get("asr")})

    return {"level": "L4", "name": "黄金集回归", "status": "fail" if fails else "ok",
            "summary": f"黄金集 {len(golden.get('items', []))} 条，fail {len(fails)}"
                       + ("（尚无基线，本次结果可作基线）" if not baseline else ""),
            "items": fails, "meta": {"current": cur}}


def write_baseline(l2_result: dict):
    cache = (l2_result.get("meta") or {}).get("cache")
    if not cache or not os.path.exists(cache):
        print("[gate] 无法建立基线：L3 没产出结果", file=sys.stderr)
        return False
    rows = [json.loads(l) for l in open(cache, encoding="utf-8") if l.strip()]
    baseline = {_golden_key(r.get("word")): {"verdict": r.get("verdict"), "asr": r.get("asr")}
                for r in rows}
    json.dump(baseline, open(BASELINE_PATH, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(f"[gate] 基线已更新：{BASELINE_PATH}（{len(baseline)} 条）")
    return True


def render_md(results, root, args) -> str:
    stamp = datetime.datetime.now().strftime("%Y-%m-%d %H:%M")
    icon = {"ok": "PASS", "warn": "WARN", "fail": "FAIL", "skip": "SKIP"}
    lines = [f"# 音频闸门报告 {stamp}", "",
             f"- 仓库：`{root}`",
             f"- 层：{', '.join(r['level'] for r in results)}",
             "", "| 层 | 检查 | 结论 | 摘要 |", "|---|---|---|---|"]
    for r in results:
        lines.append(f"| {r['level']} | {r['name']} | {icon.get(r['status'], r['status'])} | {r['summary']} |")
    for r in results:
        items = r.get("items") or []
        if not items:
            continue
        lines += ["", f"## {r['level']} {r['name']}（{len(items)} 条）", ""]
        for it in items[:80]:
            lines.append("- `" + json.dumps(it, ensure_ascii=False) + "`")
        if len(items) > 80:
            lines.append(f"- …其余 {len(items) - 80} 条见 gate_result.json")
    for r in results:
        ex = r.get("exempt") or []
        if not ex:
            continue
        lines += ["", f"## {r['level']} 已豁免（{len(ex)} 项）", ""]
        for it in ex[:80]:
            lines.append("- `" + json.dumps(it, ensure_ascii=False) + "`")
    risk = (results and [r for r in results if r["level"] == "L1"][:1])
    if risk:
        rs = (risk[0].get("meta") or {}).get("risk_sentences") or []
        if rs:
            lines += ["", f"## L1 高危例句（{len(rs)} 句，必须进 L2 全量 + 黄金集）", "",
                      "| 词 | 句 | 风险 |", "|---|---|---|"]
            for x in rs[:60]:
                lines.append(f"| {x['word']} | {x['sentence']} | {'、'.join(x['tags'])} |")
    return "\n".join(lines) + "\n"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=default_root())
    ap.add_argument("--levels", default="L0,L1,L2,L3,L4")
    ap.add_argument("--out", default=None)
    ap.add_argument("--mode", default="words", choices=["words", "sentences"])
    ap.add_argument("--lang", default="us")
    ap.add_argument("--model", default="base.en")
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--kokoro-dir", default=None)
    ap.add_argument("--voice", type=int, default=3)
    ap.add_argument("--probe", type=int, default=0, help="L0 抽查音频条数，0=全量")
    ap.add_argument("--lexicon-dir", default=None, help="L2 词典目录，默认 AnkiDroid/src/main/assets/tts/kokoro")
    ap.add_argument("--update-golden", action="store_true")
    ap.add_argument("--from-cache", default=None,
                    help="L3 复用某份 l2_words_*.jsonl 只重判不重跑（调判定口径时用）")
    ap.add_argument("--incremental", action="store_true",
                    help="配合 --from-cache：只重听音频比缓存新的词条（新增/重生成的词），其余复用")
    ap.add_argument("--allow-skip", action="store_true", help="skip 不算失败（仅用于本地调试）")
    ap.add_argument("--strict-audio", action="store_true",
                    help="L0 恢复旧口径：运行时 TTS 词条（音频字段全空）也判 fail")
    args = ap.parse_args()

    levels = [x.strip().upper() for x in args.levels.split(",")]
    if "ALL" in levels:
        levels = ["L0", "L1", "L2", "L3", "L4"]
    root = os.path.abspath(args.root)
    out = os.path.abspath(args.out or os.path.join(os.getcwd(), "gate_out"))
    os.makedirs(out, exist_ok=True)

    results, asr = [], None
    for lv in levels:
        if lv == "L0":
            results.append(checks_static.run(root, sample_probe=args.probe, strict_audio=args.strict_audio))
        elif lv == "L1":
            results.append(checks_phoneme.run(root))
        elif lv == "L2":
            results.append(checks_lexicon.run(root, lex_dir=args.lexicon_dir))
        elif lv == "L3":
            asr = checks_asr.run(root, mode=args.mode, lang=args.lang, model_name=args.model,
                                 limit=args.limit, kokoro_dir=args.kokoro_dir, voice=args.voice,
                                 lex_dir=args.lexicon_dir, from_cache=args.from_cache,
                                 incremental=args.incremental)
            results.append(asr)
        elif lv == "L4":
            results.append(level_golden(root, asr or {"status": "skip"}))
        else:
            print(f"[gate] 未知层 {lv}", file=sys.stderr)

    if args.update_golden and asr:
        write_baseline(asr)

    md = render_md(results, root, args)
    open(os.path.join(out, "gate_report.md"), "w", encoding="utf-8").write(md)
    json.dump({"generated": datetime.datetime.now().isoformat(timespec="seconds"),
               "root": root, "levels": levels, "results": results},
              open(os.path.join(out, "gate_result.json"), "w", encoding="utf-8"),
              ensure_ascii=False, indent=1)

    for r in results:
        print(f"[{r['level']}] {r['status'].upper():5s} {r['name']} — {r['summary']}")
    print(f"[gate] 报告：{os.path.join(out, 'gate_report.md')}")

    if any(r["status"] == "fail" for r in results):
        return 1
    if any(r["status"] == "skip" for r in results) and not args.allow_skip:
        print("[gate] 有层未跑通（skip），按 fail-closed 规则视为未通关；本地调试可加 --allow-skip", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
