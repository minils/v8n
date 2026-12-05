# Course sources: German (base) → Russian (target)

One file per course. Format (UTF-8, `|`-separated, comment lines start with `#!`):

```
@course <slug>
@title <course title in the base language>
@icon <emoji>
@description <short description in the base language>

## <lesson title in the base language>
<target word> | <base translation> | <target example sentence> | <base example sentence>
```

Every lesson must contain exactly 15 words. Run `python3 tools/build_dataset.py`
to validate the sources and regenerate `app/src/main/assets/courses/de-ru.json`.
