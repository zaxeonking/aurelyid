package com.musicverse.shared.domain.lyrics

// Diport dari LyricsUtils.kt milik Mochy Music (GPL-3.0): perbaikan teks/waktu kata dari sumber lirik.

private val UNSPACED = setOf(LyricScript.Script.HAN, LyricScript.Script.KANA, LyricScript.Script.THAI)
private const val NO_SPACE_BEFORE = ",.!?;:)]}…"
private const val NO_SPACE_AFTER = "([{"
private val CONTRACTION = Regex("^['’](s|t|re|ll|m|ve|d)$", RegexOption.IGNORE_CASE)
private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|apos|quot|lt|gt|nbsp|amp);")

private fun decodeEntity(text: String): String =
    ENTITY.replace(text) { m ->
        val key = m.groupValues[1]
        when (key) {
            "apos" -> "'"
            "quot" -> "\""
            "lt" -> "<"
            "gt" -> ">"
            "nbsp" -> " "
            "amp" -> "&"
            else -> {
                val code = if (key.startsWith("#x")) key.drop(2).toIntOrNull(16) else key.drop(1).toIntOrNull()
                // Hanya BMP; di luar itu dibiarkan apa adanya.
                if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
            }
        }
    }

private fun spacedScript(text: String): Boolean =
    LyricScript.dominantScript(text).let { it !in UNSPACED && it != LyricScript.Script.UNKNOWN }

private fun unspacedChar(c: Char): Boolean = LyricScript.dominantScript(c.toString()) in UNSPACED

/** Beberapa baris berstempel sama dan tanpa waktu kata = lirik polos yang dibungkus LRC. */
fun isUnsyncedLines(lines: List<LyricLine>): Boolean =
    lines.size >= 2 && lines.all { it.words.isEmpty() && it.time == lines.first().time }

/** Waktu kata yang sebenarnya potongan suku kata (tampil kacau kata per kata). */
fun isSyllableSplit(lines: List<LyricLine>): Boolean {
    if (lines.size < 4) return false
    var checked = 0
    var flagged = 0
    for (line in lines) {
        val letters = line.text.filter(Char::isLetter)
        if (letters.isEmpty() || letters.count { it.code < 0x250 } < letters.length * 0.9) continue
        val tokens = line.text.split(Regex("\\s+")).filter { it.any(Char::isLetter) }
        if (tokens.size < 4) continue
        checked++
        val lengths = tokens.map { it.count(Char::isLetter) }
        if (lengths.count { it <= 3 } >= lengths.size * 0.8 && lengths.average() < 2.8) flagged++
    }
    return checked >= 4 && flagged >= checked * 0.65
}

/** Sumber membuang semua spasi: minimal 3 baris berkata banyak dan 4/5-nya menempel. */
private fun spacesDropped(lines: List<LyricLine>): Boolean {
    val timed = lines.filter { l -> l.words.count { it.text.isNotBlank() } >= 2 && spacedScript(l.text) }
    if (timed.size < 3) return false
    val glued = timed.filter { l -> l.text.none(Char::isWhitespace) }
    if (glued.size * 5 < timed.size * 4) return false
    return glued.sumOf { l -> l.words.count { it.text.isNotBlank() } } >= glued.size * 3
}

private fun addSpaces(words: List<LyricWord>): List<LyricWord> {
    val pieces = words.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim()) }
    return pieces.mapIndexed { i, word ->
        val next = pieces.getOrNull(i + 1)?.text
        val space =
            next != null && next.first() !in NO_SPACE_BEFORE && !CONTRACTION.matches(next) && word.text.last() !in NO_SPACE_AFTER
        if (space) word.copy(text = word.text + " ") else word
    }
}

/** Potongan tanpa spasi di antaranya digabung jadi satu kata: mulai dari yang pertama, selesai di yang terakhir. */
private fun mergePieces(words: List<LyricWord>): List<LyricWord> {
    val out = ArrayList<LyricWord>(words.size)
    for (word in words) {
        val prev = out.lastOrNull()
        val glued =
            prev != null && prev.text.isNotEmpty() && word.text.isNotEmpty() &&
                !prev.text.last().isWhitespace() && !word.text.first().isWhitespace() &&
                !unspacedChar(prev.text.last()) && !unspacedChar(word.text.first())
        if (glued) {
            out[out.lastIndex] = LyricWord(prev!!.time, maxOf(prev.end, word.end), prev.text + word.text)
        } else {
            out.add(word)
        }
    }
    return out
}

fun repairLines(lines: List<LyricLine>): List<LyricLine> {
    val dropped = spacesDropped(lines)
    return lines.map { line ->
        var words = line.words.map { it.copy(text = decodeEntity(it.text)) }
        var text = decodeEntity(line.text)
        if (words.size > 1) {
            if (dropped && text.none(Char::isWhitespace) && spacedScript(text)) {
                words = addSpaces(words)
                text = words.joinToString("") { it.text }.trim()
            }
            words = mergePieces(words)
        }
        line.copy(text = text, words = words)
    }
}

/** Dipakai pada setiap hasil lirik. Aman dipanggil berulang. */
fun repairLyrics(result: LyricsResult): LyricsResult =
    when {
        result !is LyricsResult.Synced -> result
        isUnsyncedLines(result.lines) ->
            LyricsResult.Plain(result.lines.map { decodeEntity(it.text) }.filter { it.isNotBlank() }, result.duration, result.source)
        else ->
            result.copy(
                lines = repairLines(result.lines),
                alternatives = result.alternatives.map { it.copy(lines = repairLines(it.lines)) },
            )
    }
