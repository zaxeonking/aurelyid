package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.domain.lyrics.LyricScript.Script

// Diport dari LyricsHelper.pickBest milik Mochy Music (GPL-3.0): pilih lirik dalam bahasa yang benar-benar dinyanyikan,
// bukan terjemahan atau lagu lain.

internal data class LyricLanguage(
    val distance: Int,
    val foreign: Boolean,
)

/** Sumber yang jawabannya berasal dari video ini sendiri, jadi bahasanya = bahasa lagu. */
private val REFERENCE_LANGUAGE = setOf(LyricOrigin.YtMusic, LyricOrigin.YtSubtitle)
private val CHINESE = setOf(LyricOrigin.Kugou, LyricOrigin.Netease, LyricOrigin.QqMusic)
private const val LATIN_KEY = "latin:"

private fun isNative(script: Script) = script != Script.LATIN && script != Script.UNKNOWN

private fun sameFamily(a: Script, b: Script): Boolean {
    val cjk = setOf(Script.HAN, Script.KANA)
    return a in cjk && b in cjk
}

private fun lyricText(result: LyricsResult): String =
    when (result) {
        is LyricsResult.Synced -> result.lines.joinToString("\n") { it.text }
        is LyricsResult.Plain -> result.lines.joinToString("\n")
        else -> ""
    }

internal fun matchesSongScript(result: LyricsResult, songScript: Script): Boolean {
    if (!isNative(songScript)) return true
    val script = LyricScript.dominantScript(lyricText(result))
    return script == songScript || sameFamily(script, songScript)
}

/** Duet (dua suara atau lebih) dan vokal latar: dua fitur mengalahkan satu, seri dimenangkan duet. */
internal fun lyricFeatureScore(result: LyricsResult): Int {
    if (result !is LyricsResult.Synced) return 0
    val voices = result.lines.filter { !it.background }.map { it.agent ?: "v1" }.distinct().size
    return (if (voices > 1) 4 else 0) + (if (result.lines.any { it.background }) 2 else 0)
}

private fun majority(keys: List<String>, minVotes: Int): String? {
    val ranked = keys.filter { it != Script.UNKNOWN.name }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    val top = ranked.firstOrNull() ?: return null
    val runnerUp = ranked.getOrNull(1)?.value ?: 0
    return top.key.takeIf { top.value >= minVotes && top.value > runnerUp }
}

/** Kunci bahasa: bahasa untuk lirik Latin yang dikenali, aksara untuk lainnya. */
private fun keysOf(scripts: List<Script>, languages: List<String?>): List<String> {
    val keys = scripts.indices.map { i ->
        if (scripts[i] == Script.LATIN) languages[i]?.let { LATIN_KEY + it } ?: Script.LATIN.name else scripts[i].name
    }
    val common = keys.filter { it.startsWith(LATIN_KEY) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    return keys.map { if (it == Script.LATIN.name && common != null) common else it }
}

internal fun judgeLyricLanguages(offers: List<LyricOffer>, songScript: Script): List<LyricLanguage> {
    if (offers.isEmpty()) return emptyList()
    val texts = offers.map { lyricText(it.result) }
    val scripts = texts.map { LyricScript.dominantScript(it) }
    val languages = texts.map { LyricScript.latinLanguage(it) }

    var reference =
        songScript.takeIf(::isNative)
            ?: offers.indices.filter { offers[it].origin in REFERENCE_LANGUAGE }.map { scripts[it] }.firstOrNull(::isNative)
    // Judul kanji saja terbaca Han; ada kana berarti lagu Jepang.
    if (reference == Script.HAN && Script.KANA in scripts) reference = Script.KANA

    val others = offers.indices.filter { offers[it].origin !in CHINESE && offers[it].origin != LyricOrigin.YtAutoCaption }
    val otherKeys = keysOf(others.map { scripts[it] }, others.map { languages[it] })
    val chineseSong =
        if (reference != null) {
            reference == Script.HAN
        } else {
            Script.KANA !in scripts && majority(otherKeys, 1) == Script.HAN.name
        }
    val songLanguage = reference?.name ?: majority(otherKeys, 1)
    val hindi = reference == Script.DEVANAGARI || Script.DEVANAGARI in scripts || "hi-Latn" in languages
    val keys = keysOf(scripts, languages)
    val voted = if (reference == null) majority(keys, 2) else null
    val trusted =
        if (reference != null || voted != null) {
            emptySet()
        } else {
            scripts.filter(::isNative).groupingBy { it }.eachCount()
                .filter { (s, n) -> n >= 2 || s == Script.KANA || s == Script.HANGUL }.keys
        }

    val scores = offers.indices.map { i ->
        val s = scripts[i]
        when {
            hindi && (s == Script.DEVANAGARI || languages[i] == "hi-Latn" || (s == Script.LATIN && languages[i] == null)) -> 3
            reference != null -> when {
                s == reference -> 3
                sameFamily(s, reference) -> 2
                s == Script.UNKNOWN -> 1
                else -> 0
            }
            voted != null -> if (keys[i] == voted) 3 else if (s == Script.UNKNOWN) 1 else 0
            trusted.isNotEmpty() -> if (s in trusted) 2 else if (s == Script.UNKNOWN) 1 else 0
            isNative(s) -> 0
            else -> 1
        }
    }
    val best = scores.max()
    return offers.indices.map { i ->
        val result = offers[i].result
        val wordOriginal =
            result is LyricsResult.Synced && result.wordSynced && scripts[i] != Script.HAN &&
                songLanguage != null && keys[i] == songLanguage
        LyricLanguage(best - scores[i], foreign = offers[i].origin in CHINESE && !chineseSong && !wordOriginal)
    }
}
