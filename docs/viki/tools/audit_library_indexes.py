#!/usr/bin/env python3
from __future__ import annotations

import collections
import json
from pathlib import Path

ROOT = Path(r"C:\Users\robb\viki\anki-fork")
LIB = ROOT / "AnkiDroid/src/main/res/raw/viki_library.json"


def main() -> int:
    lib = json.loads(LIB.read_text(encoding="utf-8"))
    E = lib["entries"]
    ref = collections.Counter()
    print("keys", list(lib.keys()), "entries", len(E), "books", len(lib["books"]))
    for b in lib["books"]:
        ids = b.get("entries") or []
        ref.update(ids)
        bad = [(pos, x) for pos, x in enumerate(ids) if not (0 <= x < len(E))]
        cnt = collections.Counter(ids)
        dups = [(pos, x, E[x]["w"]) for pos, x in enumerate(ids) if cnt[x] > 1]
        print(
            b["code"],
            "total=", b.get("total"),
            "ids=", len(ids),
            "units=", len(b.get("units") or []),
            "lessons=", len(b.get("lessons") or []),
            "bad=", bad,
            "dupslots=", dups,
        )
    orphans = [(i, E[i].get("w")) for i in range(len(E)) if ref[i] == 0]
    print("orphan entries not referenced:", len(orphans), orphans[:50])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())