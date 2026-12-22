package id.my.aurely.shared.domain.lyrics

data class LyricWord(
    val time: Double,
    val end: Double,
    val text: String,
)

data class LyricLine(
    val time: Double,
    val text: String,
    val end: Double? = null,
    val words: List<LyricWord> = emptyList(),
    val agent: String? = null,
    val background: Boolean = false,
    val translation: String? = null,
    val transliteration: String? = null,
    val transliterationWords: List<LyricWord> = emptyList(),
) {
    val hasRealWordTiming: Boolean get() = words.isNotEmpty()
}

private const val DEFAULT_WORD_SPAN_S = 0.5

fun finalizeLines(lines: List<LyricLine>): List<LyricLine> =
    lines.mapIndexed { i, line ->
        val nextTime = lines.getOrNull(i + 1)?.time
        if (line.words.isNotEmpty()) {
            val fixed =
                line.words.mapIndexed { w, word ->
                    if (word.end > word.time) {
                        word
                    } else {
                        val following = line.words.getOrNull(w + 1)?.time ?: nextTime
                        val end = if (following != null && following > word.time) following else word.time + DEFAULT_WORD_SPAN_S
                        word.copy(end = end)
                    }
                }
            line.copy(words = fixed, end = line.end ?: fixed.last().end)
        } else if (line.end == null && nextTime != null && nextTime > line.time) {
            line.copy(end = nextTime)
        } else {
            line
        }
    }

fun findActiveLine(
    lines: List<LyricLine>,
    time: Double,
): Int {
    var low = 0
    var high = lines.size - 1
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].time <= time) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}
