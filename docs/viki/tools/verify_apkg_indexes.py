#!/usr/bin/env python3
from __future__ import annotations

import json
import sqlite3
import tempfile
import zipfile
from pathlib import Path

APKG = Path(r"C:\Users\robb\viki\anki-fork\docs\viki\dist\VikiWords-全库-一份.apkg")


def main() -> int:
    with zipfile.ZipFile(APKG) as z:
        names = z.namelist()
        print("zip entries sample", names[:10], "count", len(names))
        db_name = next(n for n in ("collection.anki2", "collection.anki21", "collection.anki21b") if n in names)
        tmp = Path(tempfile.gettempdir()) / "viki_verify_col.anki2"
        tmp.write_bytes(z.read(db_name))
        media = json.loads(z.read("media")) if "media" in names else {}
        print("db", db_name, "media files", len(media))
    con = sqlite3.connect(tmp)
    cur = con.cursor()
    n_notes = cur.execute("select count(*) from notes").fetchone()[0]
    n_cards = cur.execute("select count(*) from cards").fetchone()[0]
    n_guid = cur.execute("select count(distinct guid) from notes").fetchone()[0]
    print("notes", n_notes, "cards", n_cards, "distinct guids", n_guid)
    # columns: id, guid, mid, mod, usn, tags, flds, sfld, csum, flags, data
    for key in ("May", "may", "adore", "miss"):
        rows = cur.execute("select guid, tags, flds from notes where sfld = ?", (key,)).fetchall()
        print("WORD", key, "rows", len(rows))
        for guid, tags, flds in rows:
            parts = flds.split("\x1f")
            print("  guid", guid, "tags", tags, "fields", len(parts), "w", parts[0], "img", parts[6], "st", parts[4].replace("\n", " / ")[:120])
    # ZK notes specifically by tag
    rows = cur.execute("select flds from notes where tags like '%XSC-ZK-2124%'").fetchall()
    print("ZK notes", len(rows))
    empty_img = [r[0].split("\x1f")[0] for r in rows if not r[0].split("\x1f")[6].strip()]
    print("ZK notes empty img", len(empty_img), empty_img[:10])
    # duplicate guids
    dups = cur.execute("select guid, count(*) c from notes group by guid having c>1 limit 10").fetchall()
    print("duplicate guids", dups)
    img_names = set()
    for (flds,) in cur.execute("select flds from notes"):
        parts = flds.split("\x1f")
        if len(parts) > 6 and parts[6].strip():
            img_names.add(parts[6].strip())
    media_names = set(media.values())
    missing = sorted(img_names - media_names)
    print("note img names", len(img_names), "missing from media", len(missing))
    if missing:
        print("missing sample", [ascii(x) for x in missing[:10]])
    con.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())