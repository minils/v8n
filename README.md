# V8Y

The name is a numeronym of **Vocabulary**: the 8 letters between the V and the Y are
replaced by an 8.

Android app for learning vocabulary. The app itself contains no words: vocabularies are
JSON files that are loaded at run time, from the device or from a URL, and stored in the
app's database. The first vocabulary is **German → Russian** ([`data/de-ru.json`](data/de-ru.json));
the data model and build tooling are language-agnostic so more pairs can be added.

## Features

- **Vocabularies loaded at run time:** a vocabulary (JSON file) is chosen with the system file
  picker or downloaded from a URL, checked and stored in an internal SQLite database. The
  settings list all installed vocabularies; there one is chosen for learning, more are added,
  and vocabularies are deleted again. Every vocabulary states which language it teaches from
  which language (e.g. *de → ru*), its content version and its licence. A vocabulary loaded
  from a URL can be updated from there; a newer version replaces it, the same version is
  reported as up to date. Loading a file with the same `pair` again also replaces it.
  Deleting a vocabulary keeps its learning progress, so it is back when the vocabulary is loaded
  again. Without a vocabulary the home screen offers to load one.
- **Courses by topic in two levels:**
  - *Basic vocabulary (A1–A2):* greetings, family, numbers & time, food, shopping, home,
    city, travel, health, work & school, leisure, nature, clothes, verbs, adjectives.
  - *Advanced (B1):* frequent words, thinking & speaking, feelings & relationships,
    society & state, economy & work, science & technology, culture & media,
    environment & climate, advanced verbs, advanced adjectives, connectors.
- **Lessons of 15 new words.** Each lesson has two parts:
  1. **Listen** – Android text-to-speech reads every word in Russian, then in German,
     followed by a Russian example sentence and its German translation. Play/pause,
     skip and tap-to-jump are supported.
  2. **Quiz** – each Russian word is shown with four German options. After answering,
     the example sentence is shown (and read aloud).
- **Mistakes are remembered** and can be practised in **short exercises** (up to 10
  words). A word leaves the list after two correct answers in a row.
- **Background playback:** lesson audio keeps playing when the app is closed or the screen
  is off. A media notification (and the lock screen) shows the current word with
  play/pause and skip to the next/previous word; inside the app a mini player shows it.
  Optionally playback continues with the next lesson.
- **Android Auto:** lessons can be browsed (levels → courses → lessons) and played in the car,
  including the mistakes ("Üben" tab) and voice search ("play fruit and vegetables on V8Y").
- **Export and import of the progress** (completed lessons and mistakes of all installed
  vocabularies) as a JSON file in the settings, e.g. to move to another device.
- Stress marks on Russian words, light/dark theme, adjustable speech rate and pauses.

After a vocabulary is loaded the app works offline. It needs a TTS voice for Russian; if none is installed it shows
a shortcut to install one (e.g. Google Speech Services → Russian).

## Dataset

Sources live in `data/<pair>/*.txt` (one file per course, see
[`data/de-ru/README.md`](data/de-ru/README.md)); `data/<pair>/vocabulary.json` holds the
content version, the two languages, the licence and the attribution. The generator validates
them (15 words per lesson, no duplicate words, complete examples, complete closed word sets,
a raised version after every change) and writes the vocabulary file `data/<pair>.json`, which
is then loaded into the app (it is not part of the APK):

```sh
# optional: stress marks from the OpenRussian dictionary (CC BY-SA 4.0)
git clone --depth 1 https://github.com/Badestrand/russian-dictionary /tmp/openrussian
python3 tools/build_dataset.py --pair de-ru --openrussian /tmp/openrussian
```

Without `--openrussian` the stress marks of the existing JSON are kept. A stress can also
be given explicitly in a source file with an apostrophe after the stressed vowel
(`до свида'ния`).

Current content (version 1): 26 courses, 65 lessons, 975 words.

- **Basic (15 courses, 600 words):** common A1/A2 basic vocabulary topics, including all
  numbers up to 20, the tens and hundreds, ordinals, all months and weekdays.
- **Advanced (11 courses, 375 words):** chosen from the most frequent lemmas of the
  [Russian National Corpus frequency list](https://en.wiktionary.org/wiki/Appendix:Frequency_dictionary_of_the_modern_Russian_language_(the_Russian_National_Corpus))
  on Wiktionary (Lyashevskaya & Sharov, CC BY-SA) that the basic courses do not cover yet,
  grouped by topic; German meanings were checked against OpenRussian.

Word lists and example sentences were written for this project.

**Completeness:** `tools/closed_sets/<language>.tsv` lists word sets of the target language
that must be contained completely (months, weekdays, numbers, pronouns, question words, …);
the generator fails if a word of such a set is missing.

**Versions:** the generator compares the new content with the existing `data/<pair>.json`.
If it differs, `version` in `data/<pair>/vocabulary.json` must be raised, otherwise the build
fails. Installed copies are updated by this number. Lesson and word ids are derived from the
position and the word, and learning progress is stored by them: new lessons are only appended
to a course, and existing words keep their spelling.

Rules for new datasets (sources, licences, completeness) are in the skill
[`.claude/skills/vocabulary-dataset/SKILL.md`](.claude/skills/vocabulary-dataset/SKILL.md).

To find candidates for new lessons:

```sh
python3 tools/fetch_frequency.py   # RNC list from Wiktionary -> data/cache/ (gitignored)
python3 tools/suggest_words.py --openrussian /tmp/openrussian --from 1 --to 3000 --pos noun,verb
```

### Research notes on open vocabulary data

| Source | Content | Licence | Use here |
| --- | --- | --- | --- |
| [OpenRussian dictionary](https://github.com/Badestrand/russian-dictionary) | ~59k Russian words with German/English translations, stress, inflection | CC BY-SA 4.0 | stress marks, word check |
| [Tatoeba](https://tatoeba.org/downloads) | sentence pairs incl. ru–de | CC BY 2.0 FR | candidate source for more example sentences |
| [Wiktionary: RNC frequency dictionary](https://en.wiktionary.org/wiki/Appendix:Frequency_dictionary_of_the_modern_Russian_language_(the_Russian_National_Corpus)) | 20,000 lemmas with part of speech, by corpus frequency | CC BY-SA | selection of the advanced words |
| [Wiktionary frequency lists](https://en.wiktionary.org/wiki/Wiktionary:Frequency_lists/Russian) | further frequency lists (Leipzig, OpenSubtitles) | CC BY / CC BY-SA | alternative frequency sources |
| Goethe/telc A1–B1 word lists | German core vocabulary | proprietary | topic orientation only |

### Loading a vocabulary into the app

*Settings → Vocabularies → Choose file* or *Load from URL*, e.g. with the file from this
repository:

```
https://raw.githubusercontent.com/minils/v8n/main/data/de-ru.json
```

### Adding a language pair

1. Create `data/<from>-<to>/` with `vocabulary.json` (version 1, languages, licence,
   attribution), `levels.tsv` and the course files; the generator finds it by `vocabulary.json`.
2. Add `tools/closed_sets/<to>.tsv` for the target language.
3. Generate the JSON (`--pair <from>-<to>`) and load it into the app. "to" (target) is always
   the language being learned, "from" (base) the learner's language; TTS locales come from the
   language codes.

### Vocabulary file format

A vocabulary is one JSON object (`data/VocabularyFormat.kt`), at most 20 MB:

```json
{
  "format": "v8y-vocabulary",
  "formatVersion": 2,
  "pair": "de-ru",
  "version": 1,
  "languages": {
    "from": { "code": "de", "name": "Deutsch" },
    "to": { "code": "ru", "name": "Russisch" }
  },
  "license": "CC-BY-SA-4.0",
  "attribution": "…",
  "levels": [ { "id": "basic", "title": "Grundwortschatz (A1–A2)" } ],
  "courses": [ {
    "id": "food", "title": "Essen und Trinken", "icon": "🍎", "description": "…", "level": "basic",
    "lessons": [ { "id": "food.2", "title": "Obst und Gemüse", "words": [ {
      "id": "food.yabloko", "target": "яблоко", "targetAccented": "я́блоко", "base": "der Apfel",
      "exampleTarget": "…", "exampleBase": "…", "pos": "noun"
    } ] } ]
  } ]
}
```

There are two version numbers:

- `formatVersion` is the version of the file format. The app reads every format up to its
  own (currently 2) and rejects newer ones with a hint to update the app. A change of the
  structure gets a new format version and a converter in `VocabularyFormat`; format 1 (flat
  `baseLanguage`/`targetLanguage` fields, no `format`, `version` or `license`) is still read
  and counts as content version 0.
- `version` is the version of the content. It grows with every change of the words; the
  update button in the settings installs a download only if its version is higher.

`languages.from` is the learner's language (translations, example translations),
`languages.to` the language being learned. Codes are BCP 47 language tags (`de`, `ru`,
`pt-BR`). `license` is an SPDX identifier.

Before a vocabulary is stored the app checks it: format marker, `formatVersion` not newer than
the app supports, `version` of at least 1, `pair` of letters, digits, `-` and `_` (it
identifies the vocabulary and its progress), valid and different language codes, language
names present, at least one word, unique ids of levels, courses, lessons and words, and no word
without `target` or `base`. Unknown fields are ignored.

Storage (`data/VocabularyDatabase.kt`): the tables `vocabulary`, `level`, `course`, `lesson`
and `word`, keyed by `pair`; deleting a vocabulary row removes everything that belongs to it.
The database schema has its own version (`VocabularyDatabase.VERSION`, currently 2) with a
migration in `onUpgrade` for every step, so installed vocabularies survive app updates.

## Progress export format

The export (`data/ProgressBackup.kt`) is plain JSON:

```json
{
  "format": "v8y-progress",
  "formatVersion": 1,
  "appVersion": "0.5.0",
  "exportedAt": 1796543865077,
  "pairs": {
    "de-ru": {
      "lessons": { "food.2": { "bestCorrect": 14, "total": 15, "lastPlayedAt": 1796543000000, "timesPlayed": 1 } },
      "mistakes": { "food.yabloko": { "wrongCount": 1, "correctStreak": 0, "lastWrongAt": 1796543000000 } }
    }
  }
}
```

Timestamps are milliseconds since the epoch. On import, the progress of the language pairs in
the file replaces the current one (after a confirmation); only installed vocabularies are imported, and
lessons and words that do not exist in them are skipped, unknown fields are ignored.

## Background playback and Android Auto

`playback/` turns the text-to-speech lesson player into a Media3 media session:

- `LessonAudio` (app-wide, in `AppGraph`) owns the active `ListenPlayer`; lesson screens,
  the mini player and the session all control the same instance.
- `TtsSessionPlayer` is a `SimpleBasePlayer` that mirrors it: every word is one media item,
  so "next"/"previous" skip words. Speech has no timeline, so there is no seek bar.
- `PlaybackService` is a `MediaLibraryService`: notification, foreground service while
  playing, playback resumption, and the browse tree from `MediaTree` for Android Auto.
- `PlaybackGuard` handles audio focus (pauses for navigation prompts and calls, resumes
  afterwards), unplugged headphones, and holds a wake lock while speaking.

Android Auto only shows sideloaded apps after enabling *Unknown sources* in Android Auto's
developer settings (tap the version number in Android Auto's settings ten times).

## Building

Requirements: JDK 17+ and the Android SDK (platform 36, build-tools 35+).

```sh
./gradlew testDebugUnitTest   # unit tests + Robolectric UI flow test (screenshots in app/build/screenshots)
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

The release build is currently signed with the local debug key so it can be sideloaded;
configure a real signing key before publishing.

## Project layout

```
app/src/main/java/de/minils/v8y/
  data/     model, vocabulary checks, download and database, progress + settings persistence
  quiz/     question and distractor generation
  tts/      coroutine wrapper around Android TextToSpeech
  lesson/   listen player, quiz and lesson session state
  playback/ media session service, Android Auto library, audio focus
  ui/       Jetpack Compose screens
data/       course sources
tools/      dataset generator, frequency list download, word suggestions
```

## Licence

- **Code**: the app and the tools are licensed under the [Apache License 2.0](LICENSE),
  Copyright 2026 minils. See [NOTICE](NOTICE). Source files carry an
  `SPDX-License-Identifier: Apache-2.0` header.
- **Course data**: the course sources and the generated vocabulary files in `data/` are
  licensed under
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), because they contain
  material from OpenRussian.org and Wiktionary (both CC BY-SA). See [data/LICENSE](data/LICENSE).
- The licence texts are bundled into the APK and shown under *Settings → About → Licences*.
- Contributions are accepted under the same licences (Apache 2.0 for code, CC BY-SA 4.0 for
  course data).
