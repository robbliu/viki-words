#!/usr/bin/env python3
"""导出词条审阅页（HTML）：三字段 + 3 条例句一览，给家长/老师抽查用

用法：
  py -3 export_review.py --books BJ-1A BJ-1B --out docs/assets/审阅_BJ-1A_1B.html
"""
from __future__ import annotations

import argparse
import html
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

CSS = """
body{font-family:-apple-system,"Segoe UI","Microsoft YaHei",sans-serif;margin:24px;background:#FDFCFA;color:#2B2320}
h1{font-size:20px;margin:0 0 4px}
.meta{color:#8A7E76;font-size:13px;margin-bottom:20px}
table{border-collapse:collapse;width:100%;font-size:13px}
th,td{border-bottom:1px solid #EDE6DF;padding:10px 12px;text-align:left;vertical-align:top}
th{background:#FAF5F0;position:sticky;top:0;font-weight:600;color:#6B5D55}
td.w{font-weight:600;white-space:nowrap}
.cn{color:#8A7E76}
.tag{display:inline-block;background:#FFF3E2;border:1px solid #F5D6B4;border-radius:8px;padding:2px 8px;margin:2px 4px 2px 0;font-size:12px}
.tag b{color:#B4592A;font-weight:600}
.empty{color:#C9BEB6;font-size:12px}
.box{background:#FBF7F3;border:1px solid #EFE6DD;border-radius:10px;padding:10px 12px;margin-bottom:18px;font-size:13px;line-height:1.7}
"""


def esc(s: str) -> str:
    return html.escape(s or "")


def phrases(raw: str) -> str:
    rows = []
    for line in (raw or "").split("\n"):
        t = line.strip()
        if not t:
            continue
        if "::" in t:
            en, cn = t.split("::", 1)
            rows.append(f'<span class="tag"><b>{esc(en)}</b> {esc(cn)}</span>')
        else:
            rows.append(f'<span class="tag"><b>{esc(t)}</b> <span class="empty">（缺中文）</span></span>')
    return "".join(rows) or '<span class="empty">未填写</span>'


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--books", nargs="+", required=True)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    wb = ROOT / "wordbank"
    parts: list[str] = []
    total = 0
    three = 0
    for code in args.books:
        data = json.loads((wb / f"{code}.json").read_text(encoding="utf-8"))
        book = data["book"]
        rows = []
        for unit in data["units"]:
            for w in unit["words"]:
                total += 1
                ens = [x for x in (w.get("example_en") or "").split("\n") if x.strip()]
                cns = [x for x in (w.get("example_cn") or "").split("\n") if x.strip()]
                if len(ens) >= 3:
                    three += 1
                ex = "".join(
                    f"<div>{i + 1}. {esc(e)}<br><span class='cn'>{esc(cns[i] if i < len(cns) else '')}</span></div>"
                    for i, e in enumerate(ens)
                )
                rows.append(
                    f"<tr><td class='w'>{esc(w['word'])}</td>"
                    f"<td>{esc(w.get('pos', ''))}<br><span class='cn'>{esc('；'.join(w.get('cn') or []))}</span></td>"
                    f"<td><b>{esc(w.get('form') or '')}</b></td>"
                    f"<td>{phrases(w.get('collocation', ''))}</td>"
                    f"<td>{phrases(w.get('confusable', ''))}</td>"
                    f"<td>{ex}</td></tr>"
                )
        parts.append(
            f"<h1>{esc(book['publisher'])} {esc(code)}（{esc(str(book['grade']))}年级{esc(str(book['term']))}）</h1>"
            f"<table><tr><th>单词</th><th>词性/释义</th><th>词形</th><th>常搭配</th><th>易混</th><th>例句（英文/中文）</th></tr>"
            + "".join(rows)
            + "</table><br>"
        )

    out = ROOT / args.out
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(
        "<!doctype html><html lang='zh'><meta charset='utf-8'>"
        f"<title>词条审阅 {esc(', '.join(args.books))}</title><style>{CSS}</style>"
        f"<div class='box'>共 <b>{total}</b> 词，例句已达 3 条 <b>{three}</b> 词。<br>"
        "检查点：词形是否与词性相符（名词给复数、动词给三单/过去式/现在分词、形容词给比较级/最高级）；"
        "搭配是否是真实说法；易混是否是孩子真会混的词；例句是否是小学能读懂的一句话。"
        "短语本身没有形态变化，「词形」留空是对的，不要硬凑。</div>"
        + "".join(parts)
        + "</html>",
        encoding="utf-8",
    )
    print(f"写出 {out} ｜ 词 {total} ｜ 例句 3 条 {three}")

    # 顺带打印缺口
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
