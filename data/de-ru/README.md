# Course sources: German (base) → Russian (target)

One file per course. Format (UTF-8, `|`-separated, comment lines start with `#!`):

```
@course <slug>
@level <level id from levels.tsv, default: the first level>
@title <course title in the base language>
@icon <emoji>
@description <short description in the base language>

## <lesson title in the base language>
<target word> | <base translation> | <target example sentence> | <base example sentence>
```

`levels.tsv` lists the difficulty levels (`id | title`), easiest first. The app groups
the courses by level on the home screen.

`vocabulary.json` holds the content version, the languages (`from`: German, `to`: Russian),
the licence and the attribution. **Raise `version` with every change of the sources**,
otherwise the generator refuses to overwrite `data/de-ru.json`.

Every lesson must contain exactly 15 words. Run `python3 tools/build_dataset.py`
to validate the sources and regenerate `data/de-ru.json`, the vocabulary file that is loaded
into the app (see the main README). Words of the closed sets in `tools/closed_sets/ru.tsv`
(months, weekdays, numbers, pronouns, …) must all be present.

Lesson ids are positional (`time.4` is the fourth lesson of `time`) and word ids come from
the Russian word, and learning progress is stored by them. So add new lessons only at the
end of a course file, and do not change the spelling of an existing word or move it to
another course.

Advanced words (level `advanced`) were picked by topic from the most frequent lemmas of
the Russian National Corpus that are not yet covered (`tools/fetch_frequency.py`,
`tools/suggest_words.py`), with German meanings checked against OpenRussian.
