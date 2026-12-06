# V8Y

The name is a numeronym of **Vocabulary**: the 8 letters between the V and the Y are
replaced by an 8.

Android app for learning vocabulary. The first language pair is **German → Russian**;
the data model and build tooling are language-agnostic so more pairs can be added.

## Features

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
- **Export and import of the progress** (completed lessons and mistakes of all language
  pairs) as a JSON file in the settings, e.g. to move to another device.
- Stress marks on Russian words, light/dark theme, adjustable speech rate and pauses.

The app works offline. It needs a TTS voice for Russian; if none is installed it shows
a shortcut to install one (e.g. Google Speech Services → Russian).

## Dataset

Sources live in `data/<pair>/*.txt` (one file per course, see
[`data/de-ru/README.md`](data/de-ru/README.md)). The generator validates them
(15 words per lesson, no duplicate words, complete examples) and writes
`app/src/main/assets/courses/<pair>.json`:

```sh
# optional: stress marks from the OpenRussian dictionary (CC BY-SA 4.0)
git clone --depth 1 https://github.com/Badestrand/russian-dictionary /tmp/openrussian
python3 tools/build_dataset.py --pair de-ru --openrussian /tmp/openrussian
```

Without `--openrussian` the stress marks of the existing JSON are kept. A stress can also
be given explicitly in a source file with an apostrophe after the stressed vowel
(`до свида'ния`).

Current content: 26 courses, 58 lessons, 870 words.

- **Basic (15 courses, 495 words):** common A1/A2 basic vocabulary topics.
- **Advanced (11 courses, 375 words):** chosen from the most frequent lemmas of the
  [Russian National Corpus frequency list](https://en.wiktionary.org/wiki/Appendix:Frequency_dictionary_of_the_modern_Russian_language_(the_Russian_National_Corpus))
  on Wiktionary (Lyashevskaya & Sharov, CC BY-SA) that the basic courses do not cover yet,
  grouped by topic; German meanings were checked against OpenRussian.

Word lists and example sentences were written for this project. To find candidates for new
lessons:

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

### Adding a language pair

1. Add the pair to `PAIRS` in `tools/build_dataset.py` and create `data/<base>-<target>/`.
2. Generate the JSON; the app lists every file in `assets/courses/` and offers a choice in
   the settings when there is more than one. "target" is always the language being learned,
   "base" the learner's language; TTS locales come from the JSON.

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
the file replaces the current one (after a confirmation); lessons and words that do not exist
in the installed app version are skipped, unknown fields are ignored.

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
  data/     model, JSON loading, progress + settings persistence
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
- **Course data**: the course sources in `data/` and the generated files in
  `app/src/main/assets/courses/` are licensed under
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), because they contain
  material from OpenRussian.org and Wiktionary (both CC BY-SA). See [data/LICENSE](data/LICENSE).
- The licence texts are bundled into the APK and shown under *Settings → About → Licences*.
- Contributions are accepted under the same licences (Apache 2.0 for code, CC BY-SA 4.0 for
  course data).
