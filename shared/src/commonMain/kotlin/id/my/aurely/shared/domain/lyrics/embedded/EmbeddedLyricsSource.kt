package id.my.aurely.shared.domain.lyrics.embedded

import id.my.aurely.shared.domain.lyrics.LyricCandidate
import id.my.aurely.shared.domain.lyrics.LyricOrigin
import id.my.aurely.shared.domain.lyrics.LyricsResult
import id.my.aurely.shared.domain.lyrics.toLyricsResult
import id.my.aurely.shared.domain.track.Track

fun interface EmbeddedLyricsSource {
    suspend fun read(track: Track): String?
}

object NoEmbeddedLyrics : EmbeddedLyricsSource {
    override suspend fun read(track: Track): String? = null
}

private val STAMP = Regex("""\[\d{1,3}:\d{2}([.:]\d{1,3})?\]""")

fun embeddedLyricsResult(raw: String): LyricsResult? {
    if (raw.isBlank()) return null
    val synced = STAMP.containsMatchIn(raw)
    val result =
        toLyricsResult(
            LyricCandidate(
                trackName = "",
                artistName = "",
                durationSeconds = null,
                instrumental = false,
                plainLyrics = raw,
                syncedLyrics = if (synced) raw else null,
                origin = LyricOrigin.Embedded,
            ),
        )
    return when (result) {
        is LyricsResult.Synced ->
            result.copy(wordSynced = result.lines.any { it.words.isNotEmpty() })
        is LyricsResult.Plain -> result
        else -> null
    }
}
