package com.musicverse.shared.data.mapper

import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.LyricsPlusLineDto
import com.musicverse.shared.data.dto.LyricsPlusSyllableDto
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.finalizeLines

/** Padanan `syllabus` -> `LyricWord` (`lyricsPlus.ts`): milidetik -> detik; tanpa `duration` berakhir di waktunya. */
private fun LyricsPlusSyllableDto.toWord(): LyricWord =
    LyricWord(
        time = timeMs / 1000,
        end = durationMs?.let { (timeMs + it) / 1000 } ?: (timeMs / 1000),
        text = text,
    )

/** Padanan `clean`: deret spasi JS jadi satu spasi, tepi dipangkas. */
private fun clean(value: String): String = value.collapseJsWhitespace().trimJs()

/** Padanan `subText`: kosong atau sama dengan teks asli = `null`. */
private fun subText(
    raw: String,
    original: String,
): String? {
    val text = clean(raw)
    return if (text.isNotEmpty() && text != original) text else null
}

/** Vokal latar: satu `(` di awal dan satu `)` di akhir dibuang (legacy `replace(/^\(|\)$/g, '')`). */
private fun stripBackgroundParens(text: String): String = text.removePrefix("(").removeSuffix(")")

private fun LyricsPlusLineDto.toLines(): List<LyricLine> {
    val words = ArrayList<LyricWord>()
    val bgWords = ArrayList<LyricWord>()
    for (syllable in syllabus) (if (syllable.isBackground) bgWords else words).add(syllable.toWord())

    val agent = singer?.lowercase()
    // Semua kata latar (tanpa kata utama) = baris ini sendiri adalah vokal latar.
    val allBackground = words.isEmpty() && bgWords.isNotEmpty()
    val main = if (allBackground) bgWords else words
    val lineText = clean(if (main.isNotEmpty()) main.joinToString("") { it.text } else text)

    val translitWords = transliterationSyllabus.map { it.toWord() }
    // Teks romanisasi: field `text`; bila kosong atau sama dengan teks baris, rangkai dari kata-katanya.
    val translit = subText(transliteration, lineText) ?: subText(translitWords.joinToString("") { it.text }, lineText)
    // Waktu kata romanisasi dipakai hanya bila rangkaian katanya memang teks romanisasi yang sama.
    val translitJoined = clean(translitWords.joinToString("") { it.text })
    val translitTimed =
        if (translit != null && translitWords.isNotEmpty() && translitJoined == translit) translitWords else emptyList()

    val line =
        LyricLine(
            time = timeMs / 1000,
            text = lineText,
            end = durationMs?.let { (timeMs + it) / 1000 },
            words = main,
            agent = agent,
            background = isBackground || allBackground,
            translation = subText(translation, lineText),
            transliteration = translit,
            transliterationWords = translitTimed,
        )
    if (words.isEmpty() || bgWords.isEmpty()) return listOf(line)
    val background =
        LyricLine(
            time = bgWords[0].time,
            text = stripBackgroundParens(clean(bgWords.joinToString("") { it.text })),
            words = bgWords,
            agent = agent,
            background = true,
        )
    return listOf(line, background)
}

/**
 * Padanan setengah akhir `parseLyricsPlus` (`utils/lyricsPlus.ts`); setengah awal (membaca JSON defensif) =
 * `parseLyricsPlusLines`. Kata `isBackground` dipisah jadi baris latar tersendiri (penyanyi sama, kurung terluar
 * dibuang); baris yang seluruh katanya latar menjadi baris latar; teks baris dibangun dari kata bila ada; terjemahan
 * dan romanisasi yang kosong atau sama dengan teks baris diabaikan; penyanyi diturunkan hurufnya (beda dari TTML,
 * T11); hasil diurutkan menurut waktu (stabil) lalu [finalizeLines].
 *
 * Waktu DTO dianggap milidetik (asumsi legacy yang belum terbukti ke server, T8): dibagi 1000 tanpa pemeriksaan.
 * `null` bila [rows] kosong.
 */
fun mapLyricsPlus(rows: List<LyricsPlusLineDto>): List<LyricLine>? {
    val lines = rows.flatMap { it.toLines() }
    if (lines.isEmpty()) return null
    return finalizeLines(lines.sortedBy { it.time })
}
