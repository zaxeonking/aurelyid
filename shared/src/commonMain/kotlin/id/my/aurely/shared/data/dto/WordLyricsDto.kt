package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

data class LyricsPlusSyllableDto(
    val timeMs: Double,
    val durationMs: Double?,
    val text: String,
    val isBackground: Boolean,
)

data class LyricsPlusLineDto(
    val timeMs: Double,
    val durationMs: Double?,
    val text: String,
    val singer: String?,
    val isBackground: Boolean,
    val syllabus: List<LyricsPlusSyllableDto>,
    val translation: String,
    val transliteration: String,
    val transliterationSyllabus: List<LyricsPlusSyllableDto>,
)

private fun JsonElement?.finiteMs(): Double? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

private fun JsonElement?.rawSubText(): String = stringOrNull() ?: asObjectOrNull()?.get("text").text()

private fun readSyllables(
    element: JsonElement?,
    withBackground: Boolean,
): List<LyricsPlusSyllableDto> =
    (element as? JsonArray).orEmpty().mapNotNull { item ->
        val syllable = item.asObjectOrNull() ?: return@mapNotNull null
        val text = syllable["text"].stringOrNull() ?: return@mapNotNull null
        val timeMs = syllable["time"].finiteMs() ?: return@mapNotNull null
        LyricsPlusSyllableDto(
            timeMs = timeMs,
            durationMs = syllable["duration"].finiteMs(),
            text = text,
            isBackground = withBackground && syllable["isBackground"].isJsonTrue(),
        )
    }

private fun readLyricsPlusLine(element: JsonElement): LyricsPlusLineDto? {
    val raw = element.asObjectOrNull() ?: return null
    val timeMs = raw["time"].finiteMs() ?: return null
    return LyricsPlusLineDto(
        timeMs = timeMs,
        durationMs = raw["duration"].finiteMs(),
        text = raw["text"].text(),
        singer = raw["element"].asObjectOrNull()?.get("singer").stringOrNull()?.takeIf { it.isNotEmpty() },
        isBackground = raw["isBackground"].isJsonTrue(),
        syllabus = readSyllables(raw["syllabus"], withBackground = true),
        translation = raw["translation"].rawSubText(),
        transliteration = raw["transliteration"].rawSubText(),
        transliterationSyllabus =
            readSyllables(raw["transliteration"].asObjectOrNull()?.get("syllabus"), withBackground = false),
    )
}

fun parseLyricsPlusLines(body: JsonElement?): List<LyricsPlusLineDto>? {
    val array = body.asObjectOrNull()?.get("lyrics") as? JsonArray ?: return null
    val lines = array.mapNotNull { readLyricsPlusLine(it) }
    return if (lines.isEmpty()) null else lines
}

fun parseBetterLyricsTtml(body: JsonElement?): String? =
    body.asObjectOrNull()?.get("ttml").stringOrNull()?.takeIf { '<' in it }

fun firstBinimumLyricsUrl(body: JsonElement?): String? {
    val results = body.asObjectOrNull()?.get("results") as? JsonArray ?: return null
    for (result in results) {
        val url = result.asObjectOrNull()?.get("lyricsUrl").stringOrNull() ?: continue
        if (url.startsWith("https://", ignoreCase = true)) return url
    }
    return null
}

private val ISRC_REGEX = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")

fun normalizeIsrc(value: String?): String? {
    val normalized = (value ?: "").replace("-", "").trimJs().uppercase()
    return if (ISRC_REGEX.matches(normalized)) normalized else null
}
