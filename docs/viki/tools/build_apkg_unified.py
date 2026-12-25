#!/usr/bin/env python3
"""把「全部册」打成 ONE 个 apkg（一份，谁也别再拆包）

数据源：AnkiDroid/src/main/res/raw/viki_library.json（21 册 + 全部词条 + 单元号）
配图：先按单词名找（wordbank/media、base/images），找不到再按词条 img 里的数字名找（viki-build/bcz/img_webp）
音频：不写进 note（App 按单词名解析 assets/audio 下的 uk/us），避免包体翻倍与音标口径打架

用法：
    python3 tools/build_apkg_unified.py --out dist
产物：
    dist/VikiWords-全库-一份.apkg
"""
from __future__ import annotations

import argparse
import collections
import json
import os
from pathlib import Path

import genanki

# genanki 默认写的 col.conf 没有 schedVer，AnkiDroid 打开后按「v1 排程」处理，
# 任何建筛牌组/取队列都会抛 BackendSchedulerUpgradeRequiredException（平板 2026-12-13 踩坑）。
# 这里把 schedVer=2 直接写进包内，装上就是 v3 排程，不需要用户再点升级。
# 注意 package.py 是 `from .apkg_col import APKG_COL` 按值导入的，必须补丁到 package 模块上。
import genanki.package as _genanki_package

_genanki_package.APKG_COL = _genanki_package.APKG_COL.replace(
    '"sortType": "noteFld",',
    '"schedVer": 2,\n        "sortType": "noteFld",',
)

from build_apkg import FIELDS, MODEL_ID, MODEL_NAME
from build_apkg_from_library import clean

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_LIB = ROOT.parents[1] / "AnkiDroid/src/main/res/raw/viki_library.json"
DEFAULT_TP = ROOT / "templates/wordorder"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--library", default=str(DEFAULT_LIB))
    ap.add_argument("--templates", default=str(DEFAULT_TP))
    ap.add_argument("--out", default=str(ROOT / "dist"))
    ap.add_argument("--name", default="VikiWords-全库-一份.apkg")
    ap.add_argument("--only-codes", default="", help="只打这些册（逗号分隔），空=全部")
    ap.add_argument("--no-base", action="store_true", help="不打基础词 155 册")
    ap.add_argument(
        "--word-image-dirs",
        default=str(ROOT / "wordbank/genimg")
        + ","
        + str(ROOT / "wordbank/media")
        + ","
        + str(ROOT.parents[1] / "AnkiDroid/src/main/assets/base/images"),
        help="按单词名匹配的图片目录（逗号分隔）；wordbank/genimg 为本轮补图（149 张 AI 插画）",
    )
    ap.add_argument(
        "--numeric-image-dirs",
        default=str(Path(os.environ.get("USERPROFILE", "")) / "viki-build/bcz/img_webp")
        + "," + str(Path(os.environ.get("HOME", "")) / "viki-build/bcz/img_webp")
        + "," + str(Path(os.environ.get("USERPROFILE", "")) / "viki-build/bcz/img_extracted"),
        help="按词条 img 数字名匹配的图片目录",
    )
    ap.add_argument(
        "--examples-extra",
        default=str(Path(os.environ.get("USERPROFILE", "")) / "viki-build"),
        help="人工手写例句补充目录（examples_extra_part*.json），按单词补足到 3 条",
    )
    args = ap.parse_args()

    lib = json.loads(Path(args.library).read_text(encoding="utf-8"))
    entries = lib["entries"]
    series = {s["id"]: s["name"] for s in lib["series"]}
    tp = Path(args.templates)

    word_pool: dict[str, Path] = {}
    for d in [x.strip() for x in args.word_image_dirs.split(",") if x.strip()]:
        p = Path(d)
        if not p.exists():
            continue
        for fp in sorted(p.rglob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                word_pool.setdefault(fp.stem.lower(), fp)
    num_pool: dict[str, Path] = {}
    for d in [x.strip() for x in args.numeric_image_dirs.split(",") if x.strip()]:
        p = Path(d)
        if not p.exists():
            continue
        for fp in sorted(p.glob("*")):
            if fp.suffix.lower() in (".webp", ".jpg", ".jpeg", ".png") and fp.is_file():
                num_pool.setdefault(fp.stem.lower(), fp)
    print(f"单词名图池 {len(word_pool)} 张；数字名图池 {len(num_pool)} 张")

    # 例句兜底：词库里还是单条的，用 wordbank 的三条版（同一单词）
    ex_pool: dict[str, tuple[str, str]] = {}
    for p in sorted((ROOT / "wordbank").glob("*.json")):
        if p.name == "registry.json" or p.name.startswith("_"):
            continue
        d = json.loads(p.read_text(encoding="utf-8"))
        if "units" not in d:
            continue
        for u in d.get("units", []):
            for it in u.get("words", []):
                en = (it.get("example_en") or "").strip()
                if len(en.split("\n")) >= 3:
                    ex_pool.setdefault(it["word"].strip().lower(), (en, (it.get("example_cn") or "").strip()))
    print(f"三条例句候补 {len(ex_pool)} 词")

    # 人工手写例句补充（把单条例句的册补到 3 条）
    ex_extra: dict[str, list[tuple[str, str]]] = {}
    xdir = Path(args.examples_extra) if args.examples_extra else None
    if xdir and xdir.exists():
        for fp in sorted(xdir.glob("examples_extra_part*.json")):
            d = json.loads(fp.read_text(encoding="utf-8"))
            for k, v in d.items():
                if k.startswith("_"):
                    continue
                pairs: list[tuple[str, str]] = []
                for i in (2, 3, 4, 5):
                    en = (v.get(f"en{i}") or "").strip()
                    if en:
                        pairs.append((en, (v.get(f"cn{i}") or "").strip()))
                if pairs:
                    key = k.strip().lower()
                    ex_extra.setdefault(key, [])
                    have_en = {e.lower() for e, _ in ex_extra[key]}
                    for e, c in pairs:
                        if e.lower() not in have_en:
                            have_en.add(e.lower())
                            ex_extra[key].append((e, c))
    print(f"手写例句补充 {len(ex_extra)} 词")

    model = genanki.Model(
        MODEL_ID,
        MODEL_NAME,
        fields=[{"name": f} for f in FIELDS],
        templates=[{"name": "认词",
                    "qfmt": (tp / "front.html").read_text(encoding="utf-8"),
                    "afmt": (tp / "back.html").read_text(encoding="utf-8")}],
        css=(tp / "styling.css").read_text(encoding="utf-8"),
    )

    decks = []
    media: list[str] = []
    media_seen: set[str] = set()
    total_notes = 0
    total_books = 0
    img_missing = 0
    one_line = 0
    # 新卡位置：Anki 的 new 队列按 due 升序取卡，due 全 0 会排不出顺序
    # （老包 8137 张卡 due=0，平板「只看新词」为 0，2026-12-13 踩坑）
    card_pos = 0
    # 同一册里若同时有 may / May 这类仅大小写不同的词条，GUID 只用小写会撞车；
    # 保留小写词原有 GUID，只给大写词加后缀（不影响其它册已有的 GUID）。
    book_lw_counts: collections.Counter[str] = collections.Counter()

    def note_for(code: str, unit: int, e: dict, tags: list[str]) -> genanki.Note:
        nonlocal img_missing, one_line, card_pos
        card_pos += 1
        pos = card_pos
        w = (e.get("w") or "").strip()
        lw = w.lower()
        guid_key = lw
        if book_lw_counts.get(lw, 0) > 1 and w != lw:
            guid_key = f"{lw}|{w}"
        # 词条显式指定的 .webp 优先（may 情态动词用 may-modal.webp，月份 May 仍走 may.jpg）
        img = None
        explicit_img = (e.get("img") or "").strip()
        if explicit_img.lower().endswith(".webp"):
            img = word_pool.get(Path(explicit_img).stem.lower())
        if not img:
            img = word_pool.get(lw)
        if not img:
            # 词形变体兜底：复数/三单/过去式、去空格、去连字符
            for cand in word_variants(lw):
                img = word_pool.get(cand)
                if img:
                    break
        if not img:
            stem = Path(e.get("img") or "").stem.lower()
            if stem:
                img = num_pool.get(stem)
        img_name = img.name if img else ""
        if not img:
            img_missing += 1
        elif img_name not in media_seen:
            media_seen.add(img_name)
            media.append(str(img))
        st = (e.get("st") or "").strip()
        sc = (e.get("sc") or "").strip()
        # 先合并去重（英中按行号对应），再补手写、最后补 wordbank 三条例句
        ens = [x.strip() for x in st.split("\n") if x.strip()]
        cns = [x.strip() for x in sc.split("\n") if x.strip()]
        pairs: list[tuple[str, str]] = []
        seen: set[str] = set()
        for i, en in enumerate(ens):
            k2 = en.lower()
            if k2 in seen:
                continue
            seen.add(k2)
            pairs.append((en, cns[i] if i < len(cns) else ""))
        for en2, cn2 in ex_extra.get(w.lower(), []):
            if len(pairs) >= 3:
                break
            if en2.lower() in seen:
                continue
            seen.add(en2.lower())
            pairs.append((en2, cn2))
        alt = ex_pool.get(w.lower())
        if alt and len(pairs) < 3:
            aens = [x.strip() for x in alt[0].split("\n") if x.strip()]
            acns = [x.strip() for x in alt[1].split("\n") if x.strip()]
            for i, en in enumerate(aens):
                if len(pairs) >= 3:
                    break
                if en.lower() in seen:
                    continue
                seen.add(en.lower())
                pairs.append((en, acns[i] if i < len(acns) else ""))
        st = "\n".join(p[0] for p in pairs)
        sc = "\n".join(p[1] for p in pairs)
        if len(pairs) < 3:
            one_line += 1
        return genanki.Note(
            model=model,
            fields=[
                w,
                clean(e.get("ipa", "")),
                "",
                clean(e.get("cn", "")),
                clean(st),
                clean(sc),
                img_name,
                "",
                "",
                clean(e.get("syl", "")),
                code,
                str(unit),
                clean(e.get("ipa", "")),
                clean(e.get("fo", "")),
                clean(e.get("co", "")),
                clean(e.get("cf", "")),
            ],
            guid=genanki.guid_for(code, guid_key),
            tags=tags + [code],
            due=pos,
        )

    only = {c.strip() for c in args.only_codes.split(",") if c.strip()}
    for book in lib["books"]:
        if only and book["code"] not in only:
            continue
        idxs = book.get("entries") or []
        if not idxs:
            print(f"{book['code']:18s} 空册，跳过")
            continue
        book_lw_counts = collections.Counter(
            (entries[x].get("w") or "").strip().lower()
            for x in idxs
            if 0 <= x < len(entries)
        )
        deck_name = f"Viki Words::{series.get(book['seriesId'], book['seriesId'])}::{book['name']}"
        deck = genanki.Deck(genanki_dummy_id(book["code"]), deck_name)
        units = book.get("units") or [0] * len(idxs)
        n = 0
        b_img_missing = 0
        b_one_line = 0
        for i, idx in enumerate(idxs):
            before_missing = img_missing
            before_one = one_line
            deck.add_note(note_for(book["code"], units[i] if i < len(units) else 0, entries[idx], []))
            if img_missing > before_missing:
                b_img_missing += 1
            if one_line > before_one:
                b_one_line += 1
            n += 1
        decks.append(deck)
        total_notes += n
        total_books += 1
        print(f"{book['code']:18s} {n:5d} 词  缺图{b_img_missing:3d}  例句不足3条{b_one_line:4d}  -> {deck_name}")

    # 基础词（155）另立一册，别和教材混
    base_path = ROOT.parents[1] / "AnkiDroid/src/main/assets/base_words.json"
    if base_path.exists() and not args.no_base:
        base = json.loads(base_path.read_text(encoding="utf-8"))
        deck = genanki.Deck(genanki_dummy_id("BASE"), "Viki Words::基础词::小学高频")
        n = 0
        for it in base.get("items", []):
            e = {
                "w": it.get("word", ""), "ipa": it.get("ipa", ""), "cn": it.get("cn", ""),
                "syl": it.get("syllable", ""), "img": it.get("image", ""),
                "st": it.get("example_en", ""), "sc": it.get("example_cn", ""),
            }
            deck.add_note(note_for("BASE", 0, e, ["基础词"]))
            n += 1
        decks.append(deck)
        total_notes += n
        total_books += 1
        print(f"{'BASE':18s} {n:5d} 词  -> Viki Words::基础词::小学高频")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    pkg = out / args.name
    genanki.Package(decks, media_files=media).write_to_file(str(pkg))
    print(
        f"\n一份包：{total_books} 册 / {total_notes} 条 / {len(media)} media"
        f" / 缺图 {img_missing} / 例句不足3条 {one_line}"
    )
    print(f"-> {pkg}  ({pkg.stat().st_size / 1e6:.1f} MB)")
    return 0


def word_variants(w: str) -> list[str]:
    out: list[str] = []
    base = w.replace("-", " ").replace("  ", " ").strip()
    cands = [
        w + "s", w + "es", w + "ing", w + "ed", w + "d",
        base.replace(" ", ""), base.replace(" ", "-"),
        w[:-1] if w.endswith("s") and len(w) > 3 else "",
        w[:-2] if w.endswith("es") and len(w) > 4 else "",
        w[:-3] if w.endswith("ing") and len(w) > 5 else "",
        w + "e",
        w.replace("our", "or"), w.replace("or", "our"),
    ]
    for c in cands:
        if c and c != w and c not in out:
            out.append(c)
    return out


def genanki_dummy_id(code: str) -> int:
    import zlib

    return zlib.crc32(f"deck::{code}".encode("utf-8")) % (1 << 31) + 1_000_000_000


if __name__ == "__main__":
    raise SystemExit(main())
