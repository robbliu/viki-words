#!/usr/bin/env python3
from __future__ import annotations

import csv
import json
import re
from pathlib import Path

PROJECT = Path(r"C:\Users\robb\Doubao\chats\2026-12-16\new-chat-19")
REPO = Path(r"C:\Users\robb\viki\anki-fork")
TRAJ = Path(
    r"C:\Users\robb\AppData\Local\Doubao\User Data\Default\.doubao\agent_mode\workspace"
    r"\.sessions\38457007487606786\agents\m_0cwGi5XhZOb\system\trajectory.jsonl"
)
MANIFEST = REPO / "docs/viki/wordbank/zk_missing_images.json"
URLS = REPO / "docs/viki/wordbank/zk_image_urls.json"


def extract_prompts() -> list[dict]:
    out: list[dict] = []
    for line in TRAJ.read_text(encoding="utf-8", errors="ignore").splitlines():
        if not line.strip():
            continue
        try:
            obj = json.loads(line)
        except json.JSONDecodeError:
            continue
        if obj.get("role") != "assistant":
            continue
        for tc in obj.get("tool_calls") or []:
            if tc.get("function", {}).get("name") != "image_gen":
                continue
            raw = tc["function"].get("arguments")
            args = json.loads(raw) if isinstance(raw, str) else raw
            for req in args.get("request_list") or []:
                out.append(
                    {
                        "image_name": req.get("image_name", ""),
                        "prompt": req.get("prompt", ""),
                        "width": req.get("width"),
                        "height": req.get("height"),
                    }
                )
    return out


def final_filename(word: str) -> str:
    # 与 build_apkg_unified 的 word_pool 口径一致：保留原词中的空格、连字符、句点与大小写
    return f"{word.strip()}.webp"


def main() -> int:
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    urls = json.loads(URLS.read_text(encoding="utf-8"))
    prompts = extract_prompts()

    words = list(urls.keys())
    if len(words) != 102 or len(prompts) != 102:
        raise SystemExit(f"count mismatch: words={len(words)} prompts={len(prompts)}")

    prompt_rows = []
    for i, (word, pr) in enumerate(zip(words, prompts), 1):
        prompt_rows.append(
            {
                "序号": i,
                "单词": word,
                "临时图片名": pr["image_name"],
                "最终文件名": final_filename(word),
                "宽": pr["width"],
                "高": pr["height"],
                "完整提示词": pr["prompt"],
            }
        )

    prompt_csv = PROJECT / "中考配图_已生成102张_完整提示词_1225.csv"
    with prompt_csv.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(prompt_rows[0].keys()))
        w.writeheader()
        w.writerows(prompt_rows)

    # 228 剩余清单
    done = set(words)
    by_word = {m["word"]: m for m in manifest["missing"]}
    remaining = [m for m in manifest["missing"] if m["word"] not in done]
    if len(remaining) != 228:
        raise SystemExit(f"remaining mismatch: {len(remaining)}")

    rem_rows = []
    for i, m in enumerate(remaining, 1):
        rem_rows.append(
            {
                "序号": i,
                "单词": m["word"],
                "最终文件名": final_filename(m["word"]),
                "中文释义": m["cn"].replace("\n", " / "),
                "例句中文": m["example_cn"],
                "清单索引": m["idx"],
            }
        )

    rem_csv = PROJECT / "中考配图_剩余228词清单_1225.csv"
    with rem_csv.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rem_rows[0].keys()))
        w.writeheader()
        w.writerows(rem_rows)

    print(f"prompts={len(prompt_rows)} -> {prompt_csv}")
    print(f"remaining={len(rem_rows)} -> {rem_csv}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())