package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.text.isJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import kotlin.math.max
import kotlin.math.min

data class TimedWords(
    val words: List<LyricWord>,
    val estimated: Boolean,
)

private const val DEFAULT_GAP_S = 6.0
private const val MIN_SPAN_S = 2.0
private const val SECONDS_PER_CHAR = 0.14

fun singingSpan(
    chars: Int,
    gap: Double,
): Double = min(gap, max(MIN_SPAN_S, chars * SECONDS_PER_CHAR))

private fun String.splitJsWords(): List<String> {
    val parts = ArrayList<String>()
    val current = StringBuilder()
    for (ch in this) {
        if (ch.isJsWhitespace()) {
            if (current.isNotEmpty()) {
                parts.add(current.toString())
                current.clear()
            }
        } else {
            current.append(ch)
        }
    }
    if (current.isNotEmpty()) parts.add(current.toString())
    return parts
}

fun wordsFor(
    line: LyricLine,
    nextTime: Double? = null,
): TimedWords {
    if (line.words.isNotEmpty()) return TimedWords(line.words, estimated = false)
    val parts = line.text.trimJs().splitJsWords()
    if (parts.isEmpty()) return TimedWords(emptyList(), estimated = true)
    val gap = if (nextTime != null && nextTime > line.time) nextTime - line.time else DEFAULT_GAP_S
    val span = singingSpan(line.text.length, gap)
    val weights = parts.map { it.length + 1 }
    val total = weights.sum().toDouble()
    var acc = 0
    val words =
        parts.mapIndexed { i, text ->
            val time = line.time + (acc / total) * span
            acc += weights[i]
            LyricWord(time = time, end = line.time + (acc / total) * span, text = if (i < parts.size - 1) "$text " else text)
        }
    return TimedWords(words, estimated = true)
}

fun activeWordIndex(
    words: List<LyricWord>,
    t: Double,
): Int {
    var low = 0
    var high = words.size - 1
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (words[mid].time <= t) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}

fun wordFill(
    word: LyricWord,
    t: Double,
): Double =
    when {
        t <= word.time -> 0.0
        t >= word.end || word.end <= word.time -> 1.0
        else -> (t - word.time) / (word.end - word.time)
    }
