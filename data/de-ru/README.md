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

Every lesson must contain exactly 15 words. Run `python3 tools/build_dataset.py`
to validate the sources and regenerate `data/de-ru.json`, the vocabulary file that is loaded
into the app (see the main README).

Advanced words (level `advanced`) were picked by topic from the most frequent lemmas of
the Russian National Corpus that are not yet covered (`tools/fetch_frequency.py`,
`tools/suggest_words.py`), with German meanings checked against OpenRussian.
