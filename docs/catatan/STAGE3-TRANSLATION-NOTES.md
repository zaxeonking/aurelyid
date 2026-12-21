# MusicVerse Translate — Stage 3

Scope requested: implement items 3, 4, and 5 only. No provider selector or API-key management was added.

## Implemented
- Meaning mode: uses the existing Google Translate endpoint adapter.
- Romanization mode: uses Android ICU transliteration (`Any-Latin; Latin-ASCII`) locally, with no network/API key.
- Pronunciation mode: uses Android ICU script transliteration for the selected target language (Japanese/Hiragana, Korean/Hangul, Chinese/Han, otherwise Latin), locally.
- Progress: reports completed lyric lines / total lines while processing.
- Cancel: cancels the active translation coroutine; lines already cached remain stored.
- Offline reuse: each output line is stored in app-private SharedPreferences using a SHA-256 key containing source language, target language, mode, and original line. Re-applying the same mode/languages can use those cached outputs without network access.

## Notes / limitations
- Meaning mode still depends on the existing unofficial Google Translate endpoint for cache misses; it cannot generate new translations offline.
- Pronunciation is script transliteration, not a semantic translation. ICU may leave unsupported language pairs unchanged.
- Romanization and pronunciation are fully on-device and can be used offline.
- Gradle build/test was not run: the supplied project has no Gradle Wrapper and this environment has no installed Gradle executable.
