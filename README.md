# v8n

Android app for learning vocabulary. The first language pair is **German → Russian**;
the data model and build tooling are language-agnostic so more pairs can be added.

## Features

- **Courses by topic** (greetings, family, numbers & time, food, shopping, home, city,
  travel, health, work & school, leisure, nature, clothes, verbs, adjectives).
- **Lessons of 15 new words.** Each lesson has two parts:
  1. **Listen** – Android text-to-speech reads every word in Russian, then in German,
     followed by a Russian example sentence and its German translation. Play/pause,
     skip and tap-to-jump are supported.
  2. **Quiz** – each Russian word is shown with four German options. After answering,
     the example sentence is shown (and read aloud).
- **Mistakes are remembered** and can be practised in **short exercises** (up to 10
  words). A word leaves the list after two correct answers in a row.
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

Current content: 15 courses, 33 lessons, 495 words. The word selection follows common
A1/A2 basic vocabulary topics; word list and example sentences were written for this
project.

### Research notes on open vocabulary data

| Source | Content | Licence | Use here |
| --- | --- | --- | --- |
| [OpenRussian dictionary](https://github.com/Badestrand/russian-dictionary) | ~59k Russian words with German/English translations, stress, inflection | CC BY-SA 4.0 | stress marks, word check |
| [Tatoeba](https://tatoeba.org/downloads) | sentence pairs incl. ru–de | CC BY 2.0 FR | candidate source for more example sentences |
| [Wiktionary frequency lists](https://en.wiktionary.org/wiki/Wiktionary:Frequency_lists/Russian) | frequency lists (Leipzig, OpenSubtitles) | CC BY / CC BY-SA | candidate source to prioritise words |
| Goethe/telc A1–B1 word lists | German core vocabulary | proprietary | topic orientation only |

### Adding a language pair

1. Add the pair to `PAIRS` in `tools/build_dataset.py` and create `data/<base>-<target>/`.
2. Generate the JSON; the app lists every file in `assets/courses/` and offers a choice in
   the settings when there is more than one. "target" is always the language being learned,
   "base" the learner's language; TTS locales come from the JSON.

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
app/src/main/java/app/v8n/
  data/     model, JSON loading, progress + settings persistence
  quiz/     question and distractor generation
  tts/      coroutine wrapper around Android TextToSpeech
  lesson/   listen player, quiz and lesson session state
  ui/       Jetpack Compose screens
data/       course sources
tools/      dataset generator
```
