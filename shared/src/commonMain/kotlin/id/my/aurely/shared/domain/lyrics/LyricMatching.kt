package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.text.JS_ANY
import id.my.aurely.shared.core.text.JS_END
import id.my.aurely.shared.core.text.JS_SPACE
import id.my.aurely.shared.core.text.JS_WORD_BOUNDARY
import id.my.aurely.shared.core.text.decomposeCanonical
import id.my.aurely.shared.core.text.trimEndJs
import id.my.aurely.shared.core.text.trimJs
import kotlin.math.abs

const val MAX_DURATION_DIFF_S = 8.0

const val MAX_ALTERNATIVE_DIFF_S = 6.0

data class LyricCandidate(
    val trackName: String,
    val artistName: String,
    val durationSeconds: Double?,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val origin: LyricOrigin,
)

private val BRACKETED = Regex("$JS_SPACE*[(\\[][^)\\]]*[)\\]]")

private val VERSION_SUFFIX =
    Regex(
        "$JS_SPACE+-$JS_SPACE+(?:$JS_ANY*$JS_WORD_BOUNDARY)?" +
            "(?:remaster(?:ed)?|live|version|edit|mix|radio|acoustic|mono|stereo|deluxe|bonus|anniversary|" +
            "single|from|ost|soundtrack|feat\\.?|ft\\.?)" +
            "$JS_WORD_BOUNDARY$JS_ANY*$JS_END",
        RegexOption.IGNORE_CASE,
    )

fun cleanTitle(title: String): String = title.replace(BRACKETED, "").replaceFirst(VERSION_SUFFIX, "").trimJs()

private val ARTIST_SEPARATOR =
    Regex(
        "$JS_SPACE*(?:,|&|;|${JS_WORD_BOUNDARY}feat\\.?|${JS_WORD_BOUNDARY}ft\\.?|" +
            "${JS_WORD_BOUNDARY}x$JS_WORD_BOUNDARY)$JS_SPACE*",
        RegexOption.IGNORE_CASE,
    )

fun primaryArtist(artists: String): String {
    val first = ARTIST_SEPARATOR.find(artists)
    return (if (first == null) artists else artists.substring(0, first.range.first)).trimJs()
}

private val NON_ALPHANUMERIC_RUN = Regex("[^\\p{L}\\p{N}]+")

internal fun normalizeLyricName(value: String): String {
    val withoutMarks =
        buildString {
            for (ch in decomposeCanonical(value)) {
                if (ch !in '\u0300'..'\u036F') append(ch)
            }
        }
    return withoutMarks.lowercase().replace(NON_ALPHANUMERIC_RUN, " ").trimJs()
}

private fun similarName(
    a: String,
    b: String,
): Boolean {
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val short = if (a.length <= b.length) a else b
    val long = if (a.length <= b.length) b else a
    return long.contains(short) && short.length.toDouble() / long.length.toDouble() >= 0.6
}

fun matchesTrack(
    trackName: String,
    artistName: String,
    title: String,
    artist: String,
): Boolean {
    val recordTitle = normalizeLyricName(cleanTitle(trackName).ifEmpty { trackName })
    if (!similarName(recordTitle, normalizeLyricName(title))) return false
    val wanted = normalizeLyricName(artist)
    val got = normalizeLyricName(artistName)
    if (wanted.isEmpty() || got.isEmpty()) return true
    return got.contains(wanted) || wanted.contains(got)
}

private val LINE_BREAK = Regex("\\r?\\n")

private fun String?.present(): Boolean = !isNullOrEmpty()

private fun lyricLineCount(record: LyricCandidate): Int {
    if (record.syncedLyrics.present()) {
        val n = parseLrc(record.syncedLyrics!!).size
        if (n > 0) return n
    }
    val plain = record.plainLyrics
    return if (plain.present()) plain!!.split(LINE_BREAK).count { it.trimJs() != "" } else 0
}

fun incompletenessPenalty(
    lines: Int,
    maxLines: Int,
): Int {
    if (maxLines <= 0 || lines <= 0) return 0
    val ratio = lines.toDouble() / maxLines.toDouble()
    return if (ratio < 0.6) 25 else if (ratio < 0.8) 10 else 0
}

fun rankCandidates(
    records: List<LyricCandidate>,
    durationSeconds: Double?,
    title: String,
    artist: String,
): List<LyricCandidate> {
    val candidates =
        records
            .filter { it.instrumental || it.syncedLyrics.present() || it.plainLyrics.present() }
            .filter { matchesTrack(it.trackName, it.artistName, title, artist) }
            .filter { r ->
                val d = r.durationSeconds
                durationSeconds == null || d == null || abs(d - durationSeconds) <= MAX_DURATION_DIFF_S
            }
            .filter { it.origin != LyricOrigin.Netease || it.durationSeconds != null }
    val counts = candidates.map { lyricLineCount(it) }
    val maxLines = counts.fold(0) { acc, n -> if (n > acc) n else acc }

    fun score(
        index: Int,
        r: LyricCandidate,
    ): Double {
        val d = r.durationSeconds
        val gap = if (durationSeconds != null && d != null) abs(d - durationSeconds) else 5.0
        return gap +
            (if (r.syncedLyrics.present()) 0 else 20) +
            (if (r.origin == LyricOrigin.Netease) 4 else 0) +
            (if (r.instrumental) 0 else incompletenessPenalty(counts[index], maxLines))
    }
    val scores = candidates.mapIndexed { i, r -> score(i, r) }
    return candidates.indices.sortedBy { scores[it] }.map { candidates[it] }
}

fun toLyricsResult(
    record: LyricCandidate,
    others: List<LyricCandidate> = emptyList(),
): LyricsResult {
    if (record.syncedLyrics.present()) {
        val lines = parseLrc(record.syncedLyrics!!)
        if (lines.isNotEmpty()) {
            val alternatives = mutableListOf<LyricVersion>()
            for (other in others) {
                if (!other.syncedLyrics.present()) continue
                val a = record.durationSeconds
                val b = other.durationSeconds
                if (a != null && b != null && abs(b - a) > MAX_ALTERNATIVE_DIFF_S) continue
                val parsed = parseLrc(other.syncedLyrics!!)
                if (parsed.isNotEmpty()) alternatives += LyricVersion(parsed, b)
            }
            return LyricsResult.Synced(lines, record.durationSeconds, alternatives, record.origin)
        }
    }
    if (record.plainLyrics.present()) {
        return LyricsResult.Plain(
            lines = record.plainLyrics!!.split(LINE_BREAK).map { it.trimEndJs() },
            duration = record.durationSeconds,
            source = record.origin,
        )
    }
    return if (record.instrumental) LyricsResult.Instrumental else LyricsResult.None
}
