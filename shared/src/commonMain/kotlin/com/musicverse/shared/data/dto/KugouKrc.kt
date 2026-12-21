package com.musicverse.shared.data.dto

import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.finalizeLines
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Kunci XOR format KRC Kugou (16 byte, berulang). */
private val KRC_KEY =
    intArrayOf(0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47, 0x51, 0x36, 0x31, 0x2d, 0xce, 0xd2, 0x6e, 0x69)

/**
 * Membuka isi `content` unduhan Kugou (`fmt=krc`): base64, empat byte awal (`krc1`) dibuang, XOR dengan [KRC_KEY],
 * lalu zlib. `null` bila salah satu langkah gagal.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun decodeKrcContent(base64: String): String? {
    val raw = runCatching { Base64.decode(base64.trim()) }.getOrNull() ?: return null
    if (raw.size <= 4) return null
    val xored = ByteArray(raw.size - 4) { i -> (raw[i + 4].toInt() xor KRC_KEY[i % KRC_KEY.size]).toByte() }
    val inflated = zlibInflateOrNull(xored) ?: return null
    return inflated.decodeToString().removePrefix("\uFEFF")
}

private val KRC_LINE = Regex("^\\[(\\d+),(\\d+)](.*)$")
private val KRC_WORD = Regex("<(\\d+),(\\d+),-?\\d+>")
private val CREDIT_PREFIX = Regex("^\\s*(作词|作曲|编曲|制作人|词|曲|演唱|歌手|混音|录音|母带|OP|SP)\\s*[:：]")

/**
 * Parser teks KRC: `[mulai_ms,durasi_ms]<offset_ms,durasi_ms,0>kata<...>kata`. Waktu kata = mulai baris + offset.
 * Baris tanpa tag kata tetap dipakai sebagai baris biasa. Baris kredit di awal (`作词 : ...`) dibuang.
 * Hasil sudah diurutkan dan lewat [finalizeLines]; `null` bila tidak ada baris sama sekali.
 */
internal fun parseKrc(text: String): List<LyricLine>? {
    val lines = ArrayList<LyricLine>()
    for (raw in text.lineSequence()) {
        val match = KRC_LINE.matchEntire(raw.trim()) ?: continue
        val start = match.groupValues[1].toLongOrNull() ?: continue
        val duration = match.groupValues[2].toLongOrNull() ?: continue
        val body = match.groupValues[3]
        val tags = KRC_WORD.findAll(body).toList()
        val words = ArrayList<LyricWord>(tags.size)
        for ((i, tag) in tags.withIndex()) {
            val offset = tag.groupValues[1].toLongOrNull() ?: continue
            val wordDuration = tag.groupValues[2].toLongOrNull() ?: continue
            val textStart = tag.range.last + 1
            val textEnd = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
            val piece = body.substring(textStart, textEnd)
            if (piece.isEmpty()) continue
            words += LyricWord((start + offset) / 1000.0, (start + offset + wordDuration) / 1000.0, piece)
        }
        val lineText = if (tags.isEmpty()) body else words.joinToString("") { it.text }
        if (lineText.isBlank()) continue
        if (lines.size < 10 && CREDIT_PREFIX.containsMatchIn(lineText)) continue
        lines +=
            LyricLine(
                time = start / 1000.0,
                text = lineText.trimEnd(),
                end = (start + duration) / 1000.0,
                words = words,
            )
    }
    if (lines.isEmpty()) return null
    return finalizeLines(lines.sortedBy { it.time })
}
