#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 minils
# SPDX-License-Identifier: Apache-2.0
"""Validate the course sources in data/<pair>/ and generate the app asset JSON.

Usage:
    python3 tools/build_dataset.py [--pair de-ru] [--openrussian PATH]

The optional --openrussian argument points to a checkout of
https://github.com/Badestrand/russian-dictionary (CC BY-SA 4.0). When given,
Russian words are enriched with stress marks (combining acute accent U+0301)
and checked against the dictionary. Without it, previously generated stress
marks are kept from the existing output file.
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WORDS_PER_LESSON = 15
STRESS = "́"
RU_VOWELS = set("аеёиоуыэюяАЕЁИОУЫЭЮЯ")

TRANSLIT = {
    "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "е": "e", "ё": "yo",
    "ж": "zh", "з": "z", "и": "i", "й": "y", "к": "k", "л": "l", "м": "m",
    "н": "n", "о": "o", "п": "p", "р": "r", "с": "s", "т": "t", "у": "u",
    "ф": "f", "х": "kh", "ц": "ts", "ч": "ch", "ш": "sh", "щ": "shch",
    "ъ": "", "ы": "y", "ь": "", "э": "e", "ю": "yu", "я": "ya",
}

# Languages: target = language being learned, base = learner's language.
PAIRS = {
    "de-ru": {"base": "de", "target": "ru", "baseName": "Deutsch", "targetName": "Русский"},
}


GERMAN_NUMBERS = {
    "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn",
    "zwanzig", "hundert", "tausend",
}


class SourceError(Exception):
    pass


def slugify(text: str) -> str:
    out = "".join(TRANSLIT.get(ch, ch) for ch in text.lower())
    out = re.sub(r"[^a-z0-9]+", "-", out).strip("-")
    return out


def guess_pos(target: str, base: str) -> str:
    """Rough part-of-speech guess, used by the app to pick similar distractors."""
    if re.match(r"^(der|die|das) ", base):
        return "noun"
    if base in GERMAN_NUMBERS:
        return "other"
    # "heiraten (Mann)" -> "heiraten"
    first_base = re.sub(r"\s*\(.*?\)", "", base.split(",")[0]).strip()
    # Verb phrases such as "знать наизусть" or "выйти замуж" start with the infinitive.
    looks_like_verb = re.search(r"(ть|ться|чь|ти)$", target.split(" ")[0]) or target.endswith("ть себя")
    if looks_like_verb and re.search(r"n$", first_base):
        return "verb"
    if re.search(r"(ый|ий|ой)$", target) and (not base[:1].isupper() or first_base.endswith("-")):
        return "adj"
    if base[:1].isupper() and base not in ("Entschuldigung",):
        return "noun"
    return "other"


def load_levels(src_dir: Path) -> list[dict]:
    """Reads levels.tsv: one "id | title" line per level, easiest first."""
    path = src_dir / "levels.tsv"
    if not path.exists():
        return [{"id": "basic", "title": "Basic"}]
    levels = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            level_id, _, title = (p.strip() for p in line.partition("|"))
            levels.append({"id": level_id, "title": title or level_id})
    if not levels:
        raise SourceError(f"{path.name}: no levels defined")
    return levels


def parse_course(path: Path) -> dict:
    meta: dict = {}
    lessons: list[dict] = []
    for lineno, raw in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("#!"):
            continue
        where = f"{path.name}:{lineno}"
        if line.startswith("@"):
            key, _, value = line[1:].partition(" ")
            meta[key] = value.strip()
        elif line.startswith("## "):
            lessons.append({"title": line[3:].strip(), "words": []})
        else:
            if not lessons:
                raise SourceError(f"{where}: word before first lesson header")
            parts = [p.strip() for p in line.split("|")]
            if len(parts) != 4 or not all(parts):
                raise SourceError(f"{where}: expected 4 non-empty fields, got {len(parts)}")
            lessons[-1]["words"].append(
                {"target": parts[0], "base": parts[1], "exampleTarget": parts[2], "exampleBase": parts[3]}
            )
    for key in ("course", "title", "icon"):
        if key not in meta:
            raise SourceError(f"{path.name}: missing @{key}")
    for i, lesson in enumerate(lessons, 1):
        if len(lesson["words"]) != WORDS_PER_LESSON:
            raise SourceError(
                f"{path.name}: lesson {i} '{lesson['title']}' has {len(lesson['words'])} words, "
                f"expected {WORDS_PER_LESSON}"
            )
    return {"meta": meta, "lessons": lessons}


# --- OpenRussian stress lookup -------------------------------------------------

POS_FILES = {"noun": "nouns.csv", "verb": "verbs.csv", "adj": "adjectives.csv", "other": "others.csv"}


def load_openrussian(path: Path) -> dict[str, dict[str, str]]:
    """Map POS -> bare word (ё folded to е) -> accented form with U+0301."""
    lookup: dict[str, dict[str, str]] = {}
    for pos, name in POS_FILES.items():
        table: dict[str, str] = {}
        with open(path / name, encoding="utf-8") as fh:
            for row in csv.DictReader(fh, delimiter="\t"):
                bare = (row.get("bare") or "").strip().lower()
                accented = (row.get("accented") or "").strip()
                if not bare or not accented:
                    continue
                key = bare.replace("ё", "е")
                table.setdefault(key, convert_accent(accented))  # files are frequency-ordered
        lookup[pos] = table
    return lookup


def convert_accent(word: str) -> str:
    """OpenRussian marks stress with an apostrophe after the vowel."""
    return word.replace("'", STRESS)


def vowel_count(word: str) -> int:
    return sum(1 for ch in word if ch in RU_VOWELS)


def accent_word(word: str, pos: str, lookup: dict[str, dict[str, str]]) -> str | None:
    key = word.lower().replace("ё", "е")
    order = [pos] + [p for p in POS_FILES if p != pos]
    for p in order:
        hit = lookup.get(p, {}).get(key)
        if hit:
            # Keep the original spelling (ё, case) and only take over the stress position.
            stripped = hit.replace(STRESS, "")
            if stripped.replace("ё", "е").lower() != key:
                continue
            idx = hit.find(STRESS)
            if idx <= 0:
                return word
            return word[:idx] + STRESS + word[idx:]
    return None


def accent_phrase(phrase: str, pos: str, lookup) -> tuple[str, list[str]]:
    missing: list[str] = []
    out: list[str] = []
    for token in phrase.split(" "):
        if vowel_count(token) <= 1 or "ё" in token:
            out.append(token)  # single-syllable words and ё need no mark
            continue
        acc = accent_word(token, pos if " " not in phrase else "other", lookup)
        if acc is None and " " in phrase:
            acc = accent_word(token, pos, lookup)
        if acc is None:
            missing.append(token)
            out.append(token)
        else:
            out.append(acc)
    return " ".join(out), missing


# --- main ----------------------------------------------------------------------


def build(pair: str, openrussian: Path | None) -> int:
    cfg = PAIRS[pair]
    src_dir = ROOT / "data" / pair
    out_path = ROOT / "app" / "src" / "main" / "assets" / "courses" / f"{pair}.json"

    previous_accents: dict[str, str] = {}
    if out_path.exists():
        old = json.loads(out_path.read_text(encoding="utf-8"))
        for c in old.get("courses", []):
            for l in c["lessons"]:
                for w in l["words"]:
                    if w.get("targetAccented"):
                        previous_accents[w["target"]] = w["targetAccented"]

    lookup = load_openrussian(openrussian) if openrussian else None
    levels = load_levels(src_dir)
    level_ids = [lv["id"] for lv in levels]

    courses = []
    seen_targets: dict[str, str] = {}
    seen_ids: set[str] = set()
    base_counter: Counter[str] = Counter()
    warnings: list[str] = []
    errors: list[str] = []

    for path in sorted(src_dir.glob("*.txt")):
        parsed = parse_course(path)
        meta = parsed["meta"]
        course_id = meta["course"]
        level = meta.get("level", level_ids[0])
        if level not in level_ids:
            errors.append(f"{path.name}: unknown level '{level}' (known: {', '.join(level_ids)})")
        lessons_out = []
        for li, lesson in enumerate(parsed["lessons"], 1):
            words_out = []
            for w in lesson["words"]:
                manual_accent = None
                if "'" in w["target"]:
                    # Explicit stress in the source: an apostrophe after the stressed vowel.
                    manual_accent = convert_accent(w["target"])
                    w["target"] = w["target"].replace("'", "")
                target = w["target"]
                key = target.lower()
                if key in seen_targets:
                    errors.append(f"duplicate target word '{target}' in {path.name} (also in {seen_targets[key]})")
                seen_targets[key] = path.name
                word_id = f"{course_id}.{slugify(target)}"
                if word_id in seen_ids:
                    errors.append(f"duplicate id {word_id}")
                seen_ids.add(word_id)
                base_counter[w["base"]] += 1
                pos = guess_pos(target, w["base"])

                accented = None
                if manual_accent is not None:
                    accented = manual_accent
                elif lookup is not None:
                    accented, missing = accent_phrase(target, pos, lookup)
                    if missing:
                        warnings.append(f"no stress found for {missing} ('{target}', {path.name})")
                else:
                    accented = previous_accents.get(target)

                entry = {"id": word_id, "target": target}
                if accented and accented != target:
                    entry["targetAccented"] = accented
                entry.update(
                    {
                        "base": w["base"],
                        "exampleTarget": w["exampleTarget"],
                        "exampleBase": w["exampleBase"],
                        "pos": pos,
                    }
                )
                words_out.append(entry)
            lessons_out.append({"id": f"{course_id}.{li}", "title": lesson["title"], "words": words_out})
        courses.append(
            {
                "id": course_id,
                "title": meta["title"],
                "icon": meta["icon"],
                "description": meta.get("description", ""),
                "level": level,
                "lessons": lessons_out,
            }
        )

    for base, count in base_counter.items():
        if count > 1:
            warnings.append(f"base translation '{base}' used {count} times")

    for w in warnings:
        print("warning:", w)
    if errors:
        for e in errors:
            print("error:", e, file=sys.stderr)
        return 1

    dataset = {
        "formatVersion": 1,
        "pair": pair,
        "baseLanguage": cfg["base"],
        "targetLanguage": cfg["target"],
        "baseLanguageName": cfg["baseName"],
        "targetLanguageName": cfg["targetName"],
        "attribution": "Word list and example sentences written for V8Y. Advanced words selected "
        "with the Russian National Corpus frequency list (Lyashevskaya & Sharov) from Wiktionary "
        "(CC BY-SA). Stress marks and translation checks from OpenRussian.org (CC BY-SA 4.0). "
        "Course data licensed under CC BY-SA 4.0.",
        "levels": levels,
        "courses": courses,
    }
    out_path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(dataset, ensure_ascii=False, indent=1)
    out_path.write_text(unicodedata.normalize("NFC", text) + "\n", encoding="utf-8")

    n_lessons = sum(len(c["lessons"]) for c in courses)
    n_words = sum(len(l["words"]) for c in courses for l in c["lessons"])
    print(f"wrote {out_path.relative_to(ROOT)}: {len(courses)} courses, {n_lessons} lessons, {n_words} words")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pair", default="de-ru", choices=sorted(PAIRS))
    ap.add_argument("--openrussian", type=Path, help="path to a russian-dictionary checkout")
    args = ap.parse_args()
    try:
        return build(args.pair, args.openrussian)
    except SourceError as exc:
        print("error:", exc, file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
