package com.musicverse.shared.data.dto

import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * Satu kata atau suku kata LyricsPlus (`syllabus`). Waktu dalam MILIDETIK dari awal lagu (belum dibagi 1000;
 * pembagian dan `finalizeLines` = Fase 17). [text] membawa spasinya sendiri (mis. `"kata "`).
 */
data class LyricsPlusSyllableDto(
    val timeMs: Double,
    /** `null` bila `duration` tidak ada atau bukan angka; legacy mengisinya nanti di `finalizeLines`. */
    val durationMs: Double?,
    val text: String,
    /** Hanya dibaca untuk `syllabus` utama; kata romanisasi selalu `false` (legacy tidak membacanya). */
    val isBackground: Boolean,
)

/**
 * Satu entri `lyrics[]` LyricsPlus (`/v2/lyrics/get`) yang dibaca defensif (padanan setengah awal `parseLyricsPlus`
 * di `utils/lyricsPlus.ts`). BELUM domain `LyricLine`: pemisahan kata latar menjadi baris sendiri, `clean`,
 * `subText`, pengurutan, dan `finalizeLines` adalah Fase 17 (N28).
 *
 * @property text `text` baris bila string, kalau tidak `""` (legacy hanya memakainya bila tak ada kata utama).
 * @property singer `element.singer`; `null` bila bukan string ATAU kosong (legacy: `if (singer)`).
 * @property translation teks mentah `translation` (string, atau `translation.text`); `""` bila tidak ada. Belum
 *   dirapikan atau dibandingkan dengan teks baris (itu `subText` legacy).
 * @property transliteration sama dengan [translation] untuk `transliteration` (string atau `.text`).
 * @property transliterationSyllabus `transliteration.syllabus` (hanya bila `transliteration` objek).
 */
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

/** Padanan `num()` `lyricsPlus.ts`: angka JSON yang berhingga; selain itu `null`. */
private fun JsonElement?.finiteMs(): Double? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

/** Padanan `subText` (tanpa perapian): string apa adanya, atau `.text` bila objek dan string; selain itu `""`. */
private fun JsonElement?.rawSubText(): String = stringOrNull() ?: asObjectOrNull()?.get("text").text()

/**
 * Padanan pembacaan `syllabus` (`parseLyricsPlus` dan `syllabusWords`): elemen yang bukan objek, tanpa `text`
 * string, atau tanpa `time` angka DILEWATI; `duration` angka opsional. [withBackground] = baca `isBackground`.
 */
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

/**
 * Padanan pembacaan `parseLyricsPlus`: badan harus objek dengan `lyrics` array; entri tanpa `time` angka dilewati.
 * `null` bila badan bukan objek, `lyrics` bukan array, atau tidak ada satu entri pun yang valid (legacy: `null`
 * untuk ketiganya). Urutan entri dipertahankan (legacy mengurutkan menurut waktu SETELAH memisahkan kata latar).
 */
fun parseLyricsPlusLines(body: JsonElement?): List<LyricsPlusLineDto>? {
    val array = body.asObjectOrNull()?.get("lyrics") as? JsonArray ?: return null
    val lines = array.mapNotNull { readLyricsPlusLine(it) }
    return if (lines.isEmpty()) null else lines
}

/**
 * Padanan `ttmlFromBetterLyrics`: BetterLyrics (`/getLyrics`) membungkus TTML sebagai string di field `ttml`.
 * `null` bila badan bukan objek, `ttml` bukan string, atau tidak memuat `<`.
 */
fun parseBetterLyricsTtml(body: JsonElement?): String? =
    body.asObjectOrNull()?.get("ttml").stringOrNull()?.takeIf { '<' in it }

/**
 * Binimum (`{total, source, results[{lyricsUrl, ...}], error}`): `lyricsUrl` pertama yang string berawalan
 * `https://` (huruf besar/kecil tidak dibedakan, `/^https:\/\//i` legacy). `null` bila `results` bukan array atau
 * tak ada yang lolos. `http://` ditolak.
 */
fun firstBinimumLyricsUrl(body: JsonElement?): String? {
    val results = body.asObjectOrNull()?.get("results") as? JsonArray ?: return null
    for (result in results) {
        val url = result.asObjectOrNull()?.get("lyricsUrl").stringOrNull() ?: continue
        if (url.startsWith("https://", ignoreCase = true)) return url
    }
    return null
}

private val ISRC_REGEX = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")

/**
 * Padanan `normalizeIsrc` (`wordLyrics.ts`): buang `-`, `trim()` JS, huruf besar; valid bila 12 karakter
 * `AA` + 3 alfanumerik + 7 angka. Tidak valid atau `null` = `null`.
 */
fun normalizeIsrc(value: String?): String? {
    val normalized = (value ?: "").replace("-", "").trimJs().uppercase()
    return if (ISRC_REGEX.matches(normalized)) normalized else null
}
