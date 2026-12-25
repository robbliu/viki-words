#!/usr/bin/env python3
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
manifest = ROOT / "wordbank" / "zk_missing_images.json"
out = ROOT / "wordbank" / "zk_missing_images.txt"
d = json.loads(manifest.read_text(encoding="utf-8"))
with out.open("w", encoding="utf-8") as f:
    for i, m in enumerate(d["missing"], 1):
        cn = m["cn"].replace("\n", " / ")
        f.write(f"{i:03d}\t{m['word']}\t{cn}\t{m['example_cn']}\n")
print(out)
