#!/usr/bin/env python3
"""Repair duplicate / out-of-range book references in viki_library.json.

Repairs (idempotent):
1. XSC-ZK-2124:
   - slot 2120: 2098 (may, duplicated at 1925) -> 3729 (May, month)
   - slot 2121: 4081 (out of range; missing 'adore') -> 3747 (adore)
2. XSC-DIEBIAN-PRI:
   - duplicate 'miss' (1580) appears twice; keep the latter slot (unit 29),
     drop the earlier slot (unit 16), total 1631 -> 1630.
   - fix 1580 examples to the verb sense 'miss' (its definition/image).
3. XSC-DIEBIAN-2619:
   - duplicate 'is' (2603) appears twice; keep the first slot, drop the second,
     total 2619 -> 2618.
4. For ZK entries with empty img and a matching wordbank/genimg/<word>.webp,
   fill the img field so the app detail page can show it.
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(r"C:\Users\robb\viki\anki-fork")
LIB = ROOT / "AnkiDroid/src/main/res/raw/viki_library.json"
GEN = ROOT / "docs/viki/wordbank/genimg"
BACKUP = Path(r"C:\Users\robb\viki-build\viki_library.before_index_repair_1225.json")


def book_by_code(lib: dict, code: str) -> dict:
    return next(b for b in lib["books"] if b["code"] == code)


def main() -> int:
    if not BACKUP.exists():
        shutil.copy2(LIB, BACKUP)
        print("backup ->", BACKUP)
    lib = json.loads(LIB.read_text(encoding="utf-8"))
    E = lib["entries"]
    changes: list[str] = []

    # 1. ZK bad refs
    zk = book_by_code(lib, "XSC-ZK-2124")
    ids = zk["entries"]
    assert E[3729]["w"] == "May" and E[3747]["w"] == "adore" and E[2098]["w"] == "may"
    if ids[2120] != 3729:
        old = ids[2120]
        ids[2120] = 3729
        changes.append(f"ZK slot 2120: {old}({E[old].get('w') if 0 <= old < len(E) else 'OUT'}) -> 3729(May)")
    if ids[2121] != 3747:
        old = ids[2121]
        ids[2121] = 3747
        changes.append(f"ZK slot 2121: {old}(OUT) -> 3747(adore)")

    # 1b. modal may (2098): split the month-sense example/image off from month May (3729)
    e = E[2098]
    if "May has thirty-one days." in (e.get("st") or ""):
        e["cn"] = "aux.可以；可能，也许"
        e["st"] = "May I come in?\nMay I use your pen?\nYou may sit here."
        e["sc"] = "我可以进来吗？\n我可以用你的钢笔吗？\n你可以坐这里。"
        e["syl"] = "may"
        e["img"] = "may-modal.webp"
        e["co"] = "May I...?::我可以……吗？\nmay be::可能是"
        e["cf"] = "May::五月（大写是月份）\ncan::能够（may 更客气，也可表示可能）"
        changes.append("entry 2098(may): modal examples/image split from May(month)")

    # 2. PRI duplicate miss
    pri = book_by_code(lib, "XSC-DIEBIAN-PRI")
    pids = pri["entries"]
    slots = [i for i, x in enumerate(pids) if x == 1580]
    if len(slots) > 1:
        drop = slots[0]  # keep the latter occurrence
        del pids[drop]
        if pri.get("units") and len(pri["units"]) == len(pids) + 1:
            del pri["units"][drop]
        if pri.get("lessons") and len(pri["lessons"]) == len(pids) + 1:
            del pri["lessons"][drop]
        pri["total"] = len(pids)
        changes.append(f"PRI dedupe miss(1580): dropped slot {drop}; total -> {pri['total']}")

    # fix miss verb examples (entry 1580)
    e = E[1580]
    if "Miss Wang is my teacher." in (e.get("st") or ""):
        e["st"] = "I miss my grandma.\nDon't miss the bus.\nWe miss our old teacher."
        e["sc"] = "我想念我的奶奶。\n别错过公交车。\n我们想念我们的老师。"
        e["co"] = "miss the bus::错过公交车\nmiss you::想念你"
        e["cf"] = "Miss::老师（大写，后面接姓）\nMr::先生（说男的老师）"
        e["syl"] = "miss"
        changes.append("entry 1580(miss): examples rewritten to verb sense")

    # 3. DIEBIAN-2619 duplicate is
    die = book_by_code(lib, "XSC-DIEBIAN-2619")
    dids = die["entries"]
    dslots = [i for i, x in enumerate(dids) if x == 2603]
    if len(dslots) > 1:
        for drop in reversed(dslots[1:]):
            del dids[drop]
            if die.get("units") and len(die["units"]) == len(dids) + 1:
                del die["units"][drop]
            if die.get("lessons") and len(die["lessons"]) == len(dids) + 1:
                del die["lessons"][drop]
        die["total"] = len(dids)
        changes.append(f"DIEBIAN-2619 dedupe is(2603): dropped slots {dslots[1:]}; total -> {die['total']}")

    # 4. fill img fields for ZK new images
    filled = 0
    for i in zk["entries"]:
        if not (0 <= i < len(E)):
            continue
        ent = E[i]
        w = (ent.get("w") or "").strip()
        if not (ent.get("img") or "").strip() and (GEN / f"{w}.webp").exists():
            ent["img"] = f"{w}.webp"
            filled += 1
    if filled:
        changes.append(f"fill img field for {filled} ZK entries from genimg")

    LIB.write_text(json.dumps(lib, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print("changes:")
    for c in changes:
        print(" -", c)
    if not changes:
        print(" (none; already repaired)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())