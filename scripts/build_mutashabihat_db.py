#!/usr/bin/env python3
"""Compile mutashabiha_*.json datasets into a compact, indexed SQLite DB asset.

Usage:
    python3 scripts/build_mutashabihat_db.py

Input directory:  data/mutashabihat/ (or app/src/main/assets/ fallback)
Output database:  app/src/main/assets/mutashabihat.db
"""

from __future__ import annotations

import glob
import json
import os
import sqlite3
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_SRC = ROOT / "data" / "mutashabihat"
ASSETS_DIR = ROOT / "app" / "src" / "main" / "assets"
OUT_DB = ASSETS_DIR / "mutashabihat.db"

# Exact ayah counts for Surahs 1..114 (matches QuranData.SURAHS)
SURAH_AYAH_COUNTS = [
    7, 286, 200, 176, 120, 165, 206, 75, 129, 109,
    123, 111, 43, 52, 99, 128, 111, 110, 98, 135,
    112, 78, 118, 64, 77, 227, 93, 88, 69, 60,
    34, 30, 73, 54, 45, 83, 182, 88, 75, 85,
    54, 53, 89, 59, 37, 35, 38, 29, 18, 45,
    60, 49, 62, 55, 78, 96, 29, 22, 24, 13,
    14, 11, 11, 18, 12, 12, 30, 52, 52, 44,
    28, 28, 20, 56, 40, 31, 50, 40, 46, 42,
    29, 19, 36, 25, 22, 17, 19, 26, 30, 20,
    15, 21, 11, 8, 8, 19, 5, 8, 8, 11,
    11, 8, 3, 9, 5, 4, 7, 3, 6, 3,
    5, 4, 5, 6,
]
assert len(SURAH_AYAH_COUNTS) == 114 and sum(SURAH_AYAH_COUNTS) == 6236

SURAH_OFFSETS = []
_acc = 0
for _c in SURAH_AYAH_COUNTS:
    SURAH_OFFSETS.append(_acc)
    _acc += _c


def abs_to_key(zero_based: int) -> tuple[str, int] | None:
    abs_ayah = zero_based + 1
    if abs_ayah < 1 or abs_ayah > 6236:
        return None
    s_idx = 0
    for i, off in enumerate(SURAH_OFFSETS):
        if off < abs_ayah:
            s_idx = i
        else:
            break
    return f"{s_idx + 1}:{abs_ayah - SURAH_OFFSETS[s_idx]}", zero_based


def extract_keys(raw) -> list[tuple[str, int]]:
    out = []
    if isinstance(raw, int):
        k = abs_to_key(raw)
        if k:
            out.append(k)
    elif isinstance(raw, list):
        for n in raw:
            if isinstance(n, int) and n >= 0:
                k = abs_to_key(n)
                if k:
                    out.append(k)
    return out


def build() -> None:
    src_dir = DEFAULT_SRC if DEFAULT_SRC.exists() and any(DEFAULT_SRC.glob("mutashabiha_*.json")) else ASSETS_DIR
    json_files = sorted(glob.glob(str(src_dir / "mutashabiha_*.json")))
    if not json_files:
        raise SystemExit(f"No mutashabiha_*.json files found in {src_dir}")

    total_json_bytes = sum(os.path.getsize(p) for p in json_files)
    tmp_db = OUT_DB.with_suffix(".db.tmp")
    if tmp_db.exists():
        tmp_db.unlink()

    conn = sqlite3.connect(tmp_db)
    cur = conn.cursor()
    cur.executescript(
        """
        PRAGMA page_size = 4096;
        PRAGMA journal_mode = OFF;
        PRAGMA synchronous = OFF;

        CREATE TABLE meta (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        );

        CREATE TABLE books (
            id INTEGER PRIMARY KEY,
            asset_file TEXT NOT NULL UNIQUE,
            book_ar TEXT NOT NULL,
            author_ar TEXT NOT NULL,
            book_id TEXT NOT NULL
        );

        CREATE TABLE book_entries (
            id INTEGER PRIMARY KEY,
            book_fk INTEGER NOT NULL,
            page INTEGER NOT NULL,
            phrase_ar TEXT NOT NULL,
            explanation_ar TEXT NOT NULL,
            FOREIGN KEY (book_fk) REFERENCES books(id)
        );

        CREATE TABLE book_links (
            from_key TEXT NOT NULL,
            to_key TEXT NOT NULL,
            entry_id INTEGER NOT NULL,
            PRIMARY KEY (from_key, to_key, entry_id)
        ) WITHOUT ROWID;

        CREATE TABLE curated_links (
            from_key TEXT NOT NULL,
            to_key TEXT NOT NULL,
            PRIMARY KEY (from_key, to_key)
        ) WITHOUT ROWID;

        CREATE TABLE verse_summary (
            verse_key TEXT PRIMARY KEY,
            abs_ayah INTEGER NOT NULL,
            distinct_book_count INTEGER NOT NULL
        ) WITHOUT ROWID;
        """
    )

    verse_abs: dict[str, int] = {}
    verse_books: dict[str, set[int]] = defaultdict(set)
    curated_edges: set[tuple[str, str]] = set()
    book_edges: set[tuple[str, str, int]] = set()
    entry_dedup: dict[tuple[str, int, str], int] = {}

    book_fk = 0
    entry_id = 0

    for path in json_files:
        name = os.path.basename(path)
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)

        if name == "mutashabiha_data.json":
            for arr in data.values():
                for item in arr:
                    src_keys = extract_keys(item.get("src", {}).get("ayah"))
                    tgt_keys = []
                    for m in item.get("muts", []):
                        tgt_keys.extend(extract_keys(m.get("ayah")))
                    for sk, s_abs in src_keys:
                        verse_abs[sk] = s_abs
                        for tk, t_abs in tgt_keys:
                            if tk != sk:
                                verse_abs[tk] = t_abs
                                curated_edges.add((sk, tk))
                                curated_edges.add((tk, sk))
                                verse_books.setdefault(sk, set())
                                verse_books.setdefault(tk, set())
            continue

        # Book JSON
        book_fk += 1
        book_ar = ""
        author_ar = ""
        book_id_str = ""
        for item in data:
            src_obj = item.get("source") or {}
            if not book_ar and src_obj.get("book_ar"):
                book_ar = src_obj.get("book_ar", "")
                author_ar = src_obj.get("author_ar", "")
                book_id_str = src_obj.get("book_id", "")
                break

        cur.execute(
            "INSERT INTO books (id, asset_file, book_ar, author_ar, book_id) VALUES (?, ?, ?, ?, ?)",
            (book_fk, name, book_ar, author_ar, book_id_str),
        )

        for item in data:
            src_keys = extract_keys(item.get("src", {}).get("ayah"))
            tgt_keys = []
            for m in item.get("muts", []):
                tgt_keys.extend(extract_keys(m.get("ayah")))
            if not src_keys or not tgt_keys:
                continue

            src_obj = item.get("source") or {}
            item_book_id = src_obj.get("book_id", book_id_str)
            page = int(src_obj.get("page", 0) or 0)
            phrase_ar = item.get("phrase_ar", "") or ""
            explanation_ar = item.get("explanation_ar", "") or ""

            dedup_key = (item_book_id, page, explanation_ar)
            eid = entry_dedup.get(dedup_key)
            if eid is None:
                entry_id += 1
                eid = entry_id
                entry_dedup[dedup_key] = eid
                cur.execute(
                    "INSERT INTO book_entries (id, book_fk, page, phrase_ar, explanation_ar) VALUES (?, ?, ?, ?, ?)",
                    (eid, book_fk, page, phrase_ar, explanation_ar),
                )

            for sk, s_abs in src_keys:
                for tk, t_abs in tgt_keys:
                    if tk != sk:
                        verse_abs[sk] = s_abs
                        verse_abs[tk] = t_abs
                        book_edges.add((sk, tk, eid))
                        book_edges.add((tk, sk, eid))
                        verse_books[sk].add(book_fk)
                        verse_books[tk].add(book_fk)

    cur.executemany("INSERT INTO curated_links (from_key, to_key) VALUES (?, ?)", curated_edges)
    cur.executemany("INSERT INTO book_links (from_key, to_key, entry_id) VALUES (?, ?, ?)", book_edges)
    cur.executemany(
        "INSERT INTO verse_summary (verse_key, abs_ayah, distinct_book_count) VALUES (?, ?, ?)",
        [(vk, verse_abs[vk], len(verse_books.get(vk, ()))) for vk in sorted(verse_abs)],
    )
    cur.execute("INSERT INTO meta (key, value) VALUES ('schema_version', '1')")

    cur.executescript(
        """
        ANALYZE;
        VACUUM;
        """
    )
    conn.commit()
    conn.close()

    OUT_DB.parent.mkdir(parents=True, exist_ok=True)
    tmp_db.replace(OUT_DB)

    db_bytes = OUT_DB.stat().st_size
    print(f"Source JSON dir : {src_dir} ({len(json_files)} files, {total_json_bytes / 1024:.1f} KB)")
    print(f"Output SQLite DB: {OUT_DB} ({db_bytes / 1024:.1f} KB)")
    print(f"  books         : {book_fk}")
    print(f"  book_entries  : {entry_id}")
    print(f"  book_links    : {len(book_edges)}")
    print(f"  curated_links : {len(curated_edges)}")
    print(f"  verse_summary : {len(verse_abs)}")


if __name__ == "__main__":
    build()
