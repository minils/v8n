#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 minils
# SPDX-License-Identifier: Apache-2.0
"""Suggest frequent Russian words that are not part of the course sources yet.

Combines the Russian National Corpus frequency list (see tools/fetch_frequency.py) with
German translations from the OpenRussian dictionary, so that a curator can pick words for
new lessons by topic.

Usage:
    python3 tools/suggest_words.py --openrussian PATH [--from 1] [--to 3000] [--pos noun,verb,adj,adv]

Output (TSV on stdout): rank, lemma, part of speech, German translations.
"""

from __future__ import annotations

import argparse
import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FREQ = ROOT / "data" / "cache" / "ru_frequency_rnc.tsv"
FILES = {"noun": "nouns.csv", "verb": "verbs.csv", "adj": "adjectives.csv", "other": "others.csv"}
RNC_POS = {"s": "noun", "v": "verb", "a": "adj", "adv": "adv"}


def norm(word: str) -> str:
    return word.lower().replace("ё", "е").replace("'", "").replace("́", "")


def existing_words(pair: str) -> set[str]:
    words: set[str] = set()
    for path in (ROOT / "data" / pair).glob("*.txt"):
        for line in path.read_text(encoding="utf-8").splitlines():
            if "|" in line and not line.startswith(("@", "#")):
                target = line.split("|")[0].strip()
                words.add(norm(target))
                words.update(norm(t) for t in target.split())
    return words


def load_translations(openrussian: Path) -> dict[tuple[str, str], str]:
    table: dict[tuple[str, str], str] = {}
    for pos, name in FILES.items():
        with open(openrussian / name, encoding="utf-8") as fh:
            for row in csv.DictReader(fh, delimiter="\t"):
                bare = norm(row.get("bare") or "")
                de = (row.get("translations_de") or "").strip()
                if bare and de:
                    table.setdefault((pos, bare), de)
    return table


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--openrussian", type=Path, required=True)
    ap.add_argument("--pair", default="de-ru")
    ap.add_argument("--from", dest="start", type=int, default=1)
    ap.add_argument("--to", dest="end", type=int, default=3000)
    ap.add_argument("--pos", default="noun,verb,adj,adv")
    args = ap.parse_args()

    if not FREQ.exists():
        print("error: run tools/fetch_frequency.py first", file=sys.stderr)
        return 1
    wanted = set(args.pos.split(","))
    have = existing_words(args.pair)
    translations = load_translations(args.openrussian)

    out = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    with open(FREQ, encoding="utf-8") as fh:
        for row in csv.DictReader(fh, delimiter="\t"):
            rank = int(row["rank"])
            if not args.start <= rank <= args.end:
                continue
            pos = RNC_POS.get(row["rnc_pos"])
            if pos not in wanted:
                continue
            lemma = row["lemma"]
            if norm(lemma) in have or not re.fullmatch(r"[а-яё-]+", lemma):
                continue
            lookup_pos = "other" if pos == "adv" else pos
            de = translations.get((lookup_pos, norm(lemma))) or translations.get(("other", norm(lemma)), "")
            de = re.sub(r"\s+", " ", de)[:120]
            out.writerow([rank, lemma, pos, de])
    return 0


if __name__ == "__main__":
    sys.exit(main())
