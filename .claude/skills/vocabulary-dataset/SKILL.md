---
name: vocabulary-dataset
description: Create or extend a V8Y vocabulary dataset (data/<pair>/ sources → data/<pair>.json) — new language pairs, new courses or lessons, corrections. Covers the source format, ids and versions, allowed data sources and licences, and the completeness rules. Use whenever words, lessons, courses or a language pair are added or changed in data/.
---

# Creating V8Y vocabulary datasets

A vocabulary is generated from hand-written sources in `data/<pair>/` by
`tools/build_dataset.py` into `data/<pair>.json` (format `v8y-vocabulary`, formatVersion 2,
see README "Vocabulary file format"). The app loads that file at run time; nothing is baked
into the APK. `<pair>` is `<from>-<to>`: **from** is the learner's language (translations),
**to** the language being learned (target words, examples, TTS).

## Workflow

1. **Sources.** One file per course in `data/<pair>/NN_<slug>.txt`, `levels.tsv`, and
   `vocabulary.json`. Format: [`data/de-ru/README.md`](../../../data/de-ru/README.md).
   ```json
   {
     "version": 1,
     "languages": { "from": { "code": "de", "name": "Deutsch" }, "to": { "code": "ru", "name": "Russisch" } },
     "license": "CC-BY-SA-4.0",
     "attribution": "Who wrote it, which sources were used and under which licence."
   }
   ```
   Language codes are BCP 47 (`de`, `ru`, `pt-BR`); names are written in the *from*
   language, because the learner reads them. `license` is an SPDX id.
2. **Raise `version`** in `vocabulary.json` by one for every change that alters the
   generated file (words, examples, titles, levels, licence, attribution). The generator
   refuses to overwrite `data/<pair>.json` with changed content and the same or a lower
   version: installed copies are only updated when the version grows.
3. **Generate and validate:**
   ```sh
   git clone --depth 1 https://github.com/Badestrand/russian-dictionary /tmp/openrussian  # for ru
   python3 tools/build_dataset.py --pair <pair> --openrussian /tmp/openrussian
   ```
   Fix every error. Read the warnings: missing stress marks are fixed by writing the stress
   in the source (`до свида'ния`, apostrophe after the stressed vowel).
4. **Test:** `./gradlew testDebugUnitTest` (DatasetTest installs every `data/*.json`).
5. **Review the diff of `data/<pair>.json`:** existing word ids must not disappear or change
   (see below), and only the intended lessons may change.
6. Commit sources and generated JSON together.

## Ids and progress — never break them

Learning progress (completed lessons, mistakes) is stored by lesson id and word id, and
copies of the vocabulary are already installed on devices.

- Lesson ids are positional: `<course>.<n>`. **Append new lessons at the end of a course**;
  never insert, reorder or delete lessons of a published version.
- Word ids are `<course>.<transliterated target>`. Do not change the spelling of a published
  target word and do not move it to another course; fix translations and examples freely.
- Never rename a course slug (`@course`) or a level id.
- A lesson whose content is replaced keeps its id; prefer appending a new lesson.

## Lessons and words

- **Exactly 15 words per lesson**, a clear topic per lesson, lesson title in the *from*
  language. Every target word occurs only once in the whole vocabulary.
- Target: the dictionary form (nouns nominative singular — plural only for plural-only
  words or plurals that are words of their own, such as дети; verbs infinitive, imperfective/perfective as separate entries only when both are
  taught; adjectives masculine). Write ё where it belongs.
- Translation: the common meaning at the course level; German nouns with article
  (`der Apfel`), several meanings separated by `, `, a hint in parentheses if ambiguous.
- Example sentence: short (≤ 10 words), natural, everyday, contains the word (any inflected
  form), at the level of the course; the translation is idiomatic, not word by word.
- Russian: stress marks for every word of more than one vowel (from OpenRussian or written
  in the source). Other target languages: no stress marks unless the language needs them.
- No offensive, political, religious, medical-advice or personal-data content; no brand
  names; no real living people in examples.
- Levels: `basic` = A1–A2, `advanced` = B1. Pick advanced words by corpus frequency
  (`tools/fetch_frequency.py`, `tools/suggest_words.py`), skipping words already present.

## Completeness

Closed word sets must be contained **completely** in a vocabulary of that target language.
They are listed in `tools/closed_sets/<to>.tsv` (`<set name> | word, word, …`, plain
spelling without stress) and enforced by the generator.

- For a new target language, **create `tools/closed_sets/<to>.tsv` first**, with at least
  the sets of `ru.tsv`: months, weekdays, seasons, times of day, yesterday/today/tomorrow
  (and the day before/after), time units, numbers 0–20, tens, hundreds, thousand/million,
  ordinals 1–10, personal and possessive pronouns, demonstratives, question words, cardinal
  directions, basic colours, core family, meals. Without the file the generator only warns.
- When a set is incomplete, add the missing words in a **new appended lesson** (e.g.
  "Die Monate"), not by inserting them into a published lesson.
- Beyond the closed sets, check each topic for obvious gaps (a family course with *Vater*
  but no *Mutter*, a calendar lesson with half the months). Numbers in the *from* language
  are listed in `GERMAN_NUMBERS` of the generator so they are classed as numerals; extend
  it (or its equivalent) for new numbers.

## Data sources and licences

The vocabulary data is licensed **CC BY-SA 4.0** (`data/LICENSE`). Only material that may
be redistributed under it may be used.

**Allowed** (record each source in `attribution` and, for a new source, in the README table):

| Source | Licence | Use |
| --- | --- | --- |
| Own writing (word lists, examples, translations) | contributed under CC BY-SA 4.0 | main content |
| [OpenRussian](https://github.com/Badestrand/russian-dictionary) | CC BY-SA 4.0 | stress, translation check, word lists |
| Wiktionary (incl. frequency lists, RNC list) | CC BY-SA 3.0/4.0 | word selection, meanings |
| [Tatoeba](https://tatoeba.org/downloads) | CC BY 2.0 FR (some CC0) | example sentences, with attribution; check each sentence |
| CC0 / public-domain data, CC BY, CC BY-SA ≤ 4.0 | compatible | with attribution |

Word lists and frequency rankings may be used to *select* words; single words and their
dictionary meanings are not protected, but copied example sentences, definitions and
curated lists with creative structure are.

**Not allowed:**

- NC (non-commercial) or ND (no-derivatives) licences, GPL-only data, "free for personal
  use", and anything without a stated licence.
- Commercial dictionaries, textbooks, course books, apps, and exam word lists
  (Goethe, telc, TORFL): use them at most to check which *topics* a level covers; never copy
  their lists, ordering or example sentences.
- Machine translation or LLM output as a source of truth: only as a draft that is checked
  word by word against a dictionary (e.g. OpenRussian, Wiktionary) and corrected.

Every vocabulary must have a non-empty `license` and an `attribution` that names all used
sources with their licences; the generator and the app reject files without them.

## Format changes

Changing the *structure* of the vocabulary file is not a dataset task: it needs a new
`formatVersion`, a reader and converter in `app/.../data/VocabularyFormat.kt` (older formats
stay readable), the generator update and tests. Changing only the *content* needs a new
`version`.
