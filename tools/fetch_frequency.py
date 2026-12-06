#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 minils
# SPDX-License-Identifier: Apache-2.0
"""Download the Russian National Corpus lemma frequency list from English Wiktionary.

Source: "Appendix:Frequency dictionary of the modern Russian language (the Russian National
Corpus)" on en.wiktionary.org, based on O. N. Lyashevskaya, S. A. Sharov: "Frequency list of
lemmata" (Wiktionary content is CC BY-SA). The list is written to
data/cache/ru_frequency_rnc.tsv as: rank, lemma, part of speech.

Usage:
    python3 tools/fetch_frequency.py
"""

from __future__ import annotations

import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "data" / "cache" / "ru_frequency_rnc.tsv"
PAGE = "Appendix:Frequency dictionary of the modern Russian language (the Russian National Corpus)"
API = "https://en.wiktionary.org/w/api.php"
USER_AGENT = "v8y-dataset-builder/0.1 (vocabulary trainer dataset tooling)"

# RNC part-of-speech tags -> the coarse tags used by the dataset.
POS_MAP = {
    "s": "noun",
    "v": "verb",
    "a": "adj",
    "adv": "other",
    "advpro": "other",
    "apro": "other",
    "spro": "other",
    "num": "other",
    "anum": "adj",
    "conj": "other",
    "pr": "other",
    "part": "other",
    "intj": "other",
    "praedic": "other",
    "parenth": "other",
}


def fetch_wikitext(page: str, api: str = API, attempts: int = 6) -> str:
    """Fetches the wikitext of a page, waiting and retrying when Wikimedia rate-limits."""
    query = urllib.parse.urlencode({"action": "parse", "page": page, "prop": "wikitext", "format": "json"})
    req = urllib.request.Request(f"{api}?{query}", headers={"User-Agent": USER_AGENT})
    for attempt in range(attempts):
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                data = json.load(resp)
            return data["parse"]["wikitext"]["*"]
        except urllib.error.HTTPError as exc:
            if exc.code not in (429, 503) or attempt == attempts - 1:
                raise
            wait = int(exc.headers.get("Retry-After") or 0) or 5 * 2**attempt
            print(f"rate limited, waiting {wait}s", file=sys.stderr)
            time.sleep(wait)
    raise RuntimeError("unreachable")


def parse(wikitext: str) -> list[tuple[int, str, str]]:
    rows = []
    for line in wikitext.splitlines():
        m = re.match(r"^#\s*\[\[([^\]|#]+)(?:[#|][^\]]*)?\]\]\s*\(([^)]+)\)", line)
        if m:
            rows.append((len(rows) + 1, m.group(1).strip(), m.group(2).strip()))
    return rows


def main() -> int:
    rows = parse(fetch_wikitext(PAGE))
    if len(rows) < 1000:
        print(f"error: only {len(rows)} entries parsed", file=sys.stderr)
        return 1
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as fh:
        fh.write("rank\tlemma\trnc_pos\tpos\n")
        for rank, lemma, pos in rows:
            fh.write(f"{rank}\t{lemma}\t{pos}\t{POS_MAP.get(pos, 'other')}\n")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(rows)} lemmas")
    return 0


if __name__ == "__main__":
    sys.exit(main())
