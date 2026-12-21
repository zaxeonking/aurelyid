package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.trimJs

/**
 * Parser LRC / eLRC (`utils/lrc.ts`). Murni teks ke [LyricLine]; tanpa jaringan, tanpa penyimpanan.
 *
 * Kelas spasi `\s` JavaScript ditulis eksplisit karena `\s` Java/Kotlin tidak sama (mis. U+FEFF, U+00A0).
 * [I] `$` pada mode MULTILINE mengikuti Java (pemisah baris termasuk U+0085); legacy JS tidak memasukkan U+0085.
 * Hanya berpengaruh pada tag `[offset:]` dengan karakter itu di belakangnya.
 */
private const val WS = "\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

private val STAMP = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
private val WORD_TAG = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
private val OFFSET_TAG =
    Regex("^[$WS]*\\[offset:[$WS]*([+-]?\\d+)[$WS]*\\][$WS]*$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

/** Penanda penyanyi di awal teks: `v1: Halo` / `v2:` (eLRC multi-penyanyi). */
private val AGENT_PREFIX = Regex("^[$WS]*(v\\d+)[$WS]*:[$WS]*", RegexOption.IGNORE_CASE)
private val LINE_BREAK = Regex("\\r?\\n")

private fun stampSeconds(
    min: String,
    sec: String,
    frac: String,
): Double = min.toDouble() * 60 + sec.toDouble() + (if (frac.isEmpty()) 0.0 else "0.$frac".toDouble())

/**
 * Padanan `parseWordTags`: `"<00:01.20>Halo <00:01.80>dunia<00:02.40>"` -> kata bertanda waktu. Tag penutup di
 * ujung memberi akhir kata terakhir; potongan kosong (tag berturut-turut, tag penutup) hanya penanda waktu.
 * Kata tanpa tag sesudahnya berakhir di waktunya sendiri (`end == time`); [finalizeLines] yang melengkapinya.
 */
fun parseWordTags(text: String): List<LyricWord> {
    val marks = WORD_TAG.findAll(text).toList()
    val words = ArrayList<LyricWord>()
    for (i in marks.indices) {
        val mark = marks[i]
        val from = mark.range.last + 1
        val to = if (i + 1 < marks.size) marks[i + 1].range.first else text.length
        val chunk = text.substring(from, to)
        if (chunk.isEmpty()) continue
        val at = stampSeconds(mark.groupValues[1], mark.groupValues[2], mark.groupValues[3])
        val next = marks.getOrNull(i + 1)
        val end = if (next != null) stampSeconds(next.groupValues[1], next.groupValues[2], next.groupValues[3]) else at
        words.add(LyricWord(time = at, end = end, text = chunk))
    }
    return words
}

/**
 * Padanan `parseLrc`: `[mm:ss.xx] teks`. Satu baris boleh punya beberapa stempel (baris diulang), tag metadata
 * (`[ar:...]`) dilewati, hasil diurutkan menurut waktu (stabil) dan dilengkapi [finalizeLines]. Teks kosong
 * dipertahankan (jeda instrumental). eLRC (`<mm:ss.xx>` per kata) mengisi `words` dan membersihkan `text`;
 * awalan `v1:`/`v2:` jadi `agent` (huruf kecil); `[offset:ms]` dihormati (positif = lirik lebih awal).
 */
fun parseLrc(raw: String): List<LyricLine> {
    val shift = OFFSET_TAG.find(raw)?.groupValues?.get(1)?.removePrefix("+")?.toDouble()?.div(1000.0) ?: 0.0
    val lines = ArrayList<LyricLine>()
    for (row in raw.split(LINE_BREAK)) {
        val stamps = STAMP.findAll(row).toList()
        if (stamps.isEmpty()) continue
        val times = stamps.map { stampSeconds(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        var rest = row.substring(stamps.last().range.last + 1)
        var agent: String? = null
        val prefix = AGENT_PREFIX.find(rest)
        if (prefix != null) {
            agent = prefix.groupValues[1].lowercase()
            rest = rest.substring(prefix.range.last + 1)
        }
        val words = if (WORD_TAG.containsMatchIn(rest)) parseWordTags(rest) else emptyList()
        val text = (if (words.isNotEmpty()) words.joinToString("") { it.text } else rest).collapseJsWhitespace().trimJs()
        for (time in times) {
            // Waktu kata ikut digeser sama seperti baris (beberapa stempel = waktu kata dari stempel pertama).
            val delta = time - times[0]
            lines.add(
                LyricLine(
                    time = time - shift,
                    text = text,
                    words = words.map { it.copy(time = it.time + delta - shift, end = it.end + delta - shift) },
                    agent = agent,
                ),
            )
        }
    }
    // sortedBy stabil (seperti Array.prototype.sort): baris berwaktu sama tetap berurutan seperti di berkas.
    return finalizeLines(lines.sortedBy { it.time })
}
