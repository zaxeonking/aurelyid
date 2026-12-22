package id.my.aurely.shared.data.mapper

import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.LyricsPlusLineDto
import id.my.aurely.shared.data.dto.LyricsPlusSyllableDto
import id.my.aurely.shared.domain.lyrics.LyricLine
import id.my.aurely.shared.domain.lyrics.LyricWord
import id.my.aurely.shared.domain.lyrics.finalizeLines

private fun LyricsPlusSyllableDto.toWord(): LyricWord =
    LyricWord(
        time = timeMs / 1000,
        end = durationMs?.let { (timeMs + it) / 1000 } ?: (timeMs / 1000),
        text = text,
    )

private fun clean(value: String): String = value.collapseJsWhitespace().trimJs()

private fun subText(
    raw: String,
    original: String,
): String? {
    val text = clean(raw)
    return if (text.isNotEmpty() && text != original) text else null
}

private fun stripBackgroundParens(text: String): String = text.removePrefix("(").removeSuffix(")")

private fun LyricsPlusLineDto.toLines(): List<LyricLine> {
    val words = ArrayList<LyricWord>()
    val bgWords = ArrayList<LyricWord>()
    for (syllable in syllabus) (if (syllable.isBackground) bgWords else words).add(syllable.toWord())

    val agent = singer?.lowercase()
    val allBackground = words.isEmpty() && bgWords.isNotEmpty()
    val main = if (allBackground) bgWords else words
    val lineText = clean(if (main.isNotEmpty()) main.joinToString("") { it.text } else text)

    val translitWords = transliterationSyllabus.map { it.toWord() }
    val translit = subText(transliteration, lineText) ?: subText(translitWords.joinToString("") { it.text }, lineText)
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

fun mapLyricsPlus(rows: List<LyricsPlusLineDto>): List<LyricLine>? {
    val lines = rows.flatMap { it.toLines() }
    if (lines.isEmpty()) return null
    return finalizeLines(lines.sortedBy { it.time })
}
