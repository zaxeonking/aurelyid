package com.musicverse.shared.domain.lyrics.modules

import com.musicverse.shared.domain.lyrics.LyricLine

/** Timed caption cue obtained from a caption source that the user/app is authorized to access. */
data class TimedCaptionCue(val startSeconds: Double, val endSeconds: Double, val text: String)

/** Translation is an injected service: this module does not scrape undocumented consumer endpoints. */
fun interface LyricsTranslationEngine {
    suspend fun translate(text: String, targetLanguage: String): String?
}

class LyricsTranslationService(private val engine: LyricsTranslationEngine) {
    suspend fun translate(lines: List<LyricLine>, targetLanguage: String): List<LyricLine> =
        lines.map { line ->
            val translated = engine.translate(line.text, targetLanguage)?.takeIf(String::isNotBlank)
            line.copy(translation = translated ?: line.translation)
        }
}

/**
 * Conservative caption-to-lyric alignment. It only assigns times when normalized text has a sufficiently strong
 * sequential match; unmatched lyric lines keep their original timestamps.
 */
object LyricsCaptionAligner {
    fun align(lyrics: List<LyricLine>, captions: List<TimedCaptionCue>, minimumScore: Double = 0.72): List<LyricLine> {
        if (lyrics.isEmpty() || captions.isEmpty()) return lyrics
        val normalized = captions.map { normalize(it.text) }
        var cursor = 0
        return lyrics.map { lyric ->
            val target = normalize(lyric.text)
            if (target.length < 3) return@map lyric
            var bestIndex = -1
            var bestScore = 0.0
            val end = minOf(captions.lastIndex, cursor + 24)
            for (index in cursor..end) {
                val candidate = normalized[index]
                val score = similarity(target, candidate)
                if (score > bestScore) { bestScore = score; bestIndex = index }
            }
            if (bestIndex < 0 || bestScore < minimumScore) lyric else {
                cursor = bestIndex + 1
                lyric.copy(time = captions[bestIndex].startSeconds, end = captions[bestIndex].endSeconds)
            }
        }
    }

    private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val shorter = minOf(a.length, b.length)
        val longer = maxOf(a.length, b.length)
        if (longer == 0 || shorter.toDouble() / longer < 0.55) return 0.0
        val previous = IntArray(b.length + 1) { it }
        val current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            for (j in previous.indices) previous[j] = current[j]
        }
        return 1.0 - previous[b.length].toDouble() / longer
    }
}

/** Parses user-provided WebVTT or SRT text; no remote caption scraping is performed. */
object TimedCaptionParser {
    private val timestamp = Regex("(?:\\d{1,2}:)?\\d{2}:\\d{2}[,.]\\d{3}")

    fun parse(text: String): List<TimedCaptionCue> {
        val blocks = text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\\n\\s*\\n"))
        val cues = mutableListOf<TimedCaptionCue>()
        for (block in blocks) {
            val lines = block.lines().map(String::trim).filter(String::isNotEmpty)
            val timingLine = lines.firstOrNull { it.contains("-->") } ?: continue
            val parts = timingLine.split("-->", limit = 2)
            if (parts.size != 2) continue
            val start = parseTimestamp(parts[0].trim()) ?: continue
            val endToken = parts[1].trim().substringBefore(' ')
            val end = parseTimestamp(endToken) ?: continue
            val bodyIndex = lines.indexOf(timingLine) + 1
            val body = lines.drop(bodyIndex).filterNot { it.startsWith("NOTE") || it.startsWith("WEBVTT") }
                .joinToString(" ") { it.replace(Regex("<[^>]*>"), "").replace(Regex("\\{[^}]*}"), "").trim() }
            if (body.isNotBlank() && end > start) cues += TimedCaptionCue(start, end, body)
        }
        return cues.sortedBy { it.startSeconds }
    }

    private fun parseTimestamp(value: String): Double? {
        if (!timestamp.matches(value)) return null
        val normalized = value.replace(',', '.')
        val parts = normalized.split(':')
        val seconds = parts.last().toDoubleOrNull() ?: return null
        val minutes = parts[parts.lastIndex - 1].toDoubleOrNull() ?: return null
        val hours = if (parts.size == 3) parts[0].toDoubleOrNull() ?: return null else 0.0
        return hours * 3600.0 + minutes * 60.0 + seconds
    }
}
