package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.isJsWhitespace
import com.musicverse.shared.core.text.trimJs
import kotlin.math.max
import kotlin.math.min

/**
 * Sinkron per kata (`utils/wordSync.ts`). Dua sumber waktu kata: ASLI (`line.words`, tepat) dan PERKIRAAN (LRC biasa:
 * kata dibobot menurut panjang huruf di rentang menyanyikan baris). `sweepGradient` legacy (string CSS) milik UI
 * dan tidak dibawa ke sini.
 */

/** Kata + waktunya. [estimated] true = waktu hanya perkiraan; UI boleh memberi animasi lebih lembut. */
data class TimedWords(
    val words: List<LyricWord>,
    val estimated: Boolean,
)

/** Baris tanpa baris berikutnya dianggap dinyanyikan dalam rentang sampai sekian detik (batas atas perkiraan). */
private const val DEFAULT_GAP_S = 6.0
private const val MIN_SPAN_S = 2.0
private const val SECONDS_PER_CHAR = 0.14

/** Lama (detik) menyanyikan satu baris: dibatasi jarak ke baris berikutnya dan perkiraan dari panjang teks. */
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

/**
 * Padanan `wordsFor`. [nextTime] = waktu baris berikutnya (batas atas perkiraan); `null` atau tidak lebih besar dari
 * waktu baris = anggap 6 dtk. Kata terakhir tidak diberi spasi; kata lain diberi satu spasi di belakangnya.
 */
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

/** Padanan `activeWordIndex`: kata terakhir yang sudah mulai pada [t]; -1 bila belum ada yang mulai. */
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

/** Padanan `wordFill`: isi sorotan 0..1 untuk satu kata pada [t] (0 belum mulai, 1 selesai). */
fun wordFill(
    word: LyricWord,
    t: Double,
): Double =
    when {
        t <= word.time -> 0.0
        t >= word.end || word.end <= word.time -> 1.0
        else -> (t - word.time) / (word.end - word.time)
    }
