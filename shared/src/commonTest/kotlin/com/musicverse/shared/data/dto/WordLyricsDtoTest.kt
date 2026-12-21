package com.musicverse.shared.data.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

private const val FULL_BODY =
    """{"type":"Word","lyrics":[""" +
        """{"time":1000,"duration":2000,"text":"Hello world","element":{"singer":"V1"},""" +
        """"syllabus":[{"time":1000,"duration":500,"text":"Hello "},""" +
        """{"time":1500,"duration":500,"text":"world"},""" +
        """{"time":2000,"duration":300,"text":"(oh)","isBackground":true}],""" +
        """"translation":{"lang":"id","text":"Halo dunia"},""" +
        """"transliteration":{"lang":"ja","text":"haro","syllabus":[""" +
        """{"time":1000,"duration":500,"text":"ha"},{"time":1500,"text":"ro","isBackground":true}]}},""" +
        """{"time":5000.5,"text":"Plain line","translation":"Baris biasa","isBackground":true}]}"""

class WordLyricsDtoTest {
    // ---- LyricsPlus ----

    @Test
    fun readsFullLyricsPlusLineWithSyllablesTranslationAndTransliteration() {
        val lines = assertNotNull(parseLyricsPlusLines(json(FULL_BODY)))

        assertEquals(2, lines.size)
        val first = lines[0]
        assertEquals(1000.0, first.timeMs)
        assertEquals(2000.0, first.durationMs)
        assertEquals("Hello world", first.text)
        assertEquals("V1", first.singer)
        assertEquals(false, first.isBackground)
        assertEquals(
            listOf(
                LyricsPlusSyllableDto(1000.0, 500.0, "Hello ", false),
                LyricsPlusSyllableDto(1500.0, 500.0, "world", false),
                LyricsPlusSyllableDto(2000.0, 300.0, "(oh)", true),
            ),
            first.syllabus,
        )
        assertEquals("Halo dunia", first.translation)
        assertEquals("haro", first.transliteration)
        // isBackground tidak dibaca untuk kata romanisasi (legacy `syllabusWords`).
        assertEquals(
            listOf(
                LyricsPlusSyllableDto(1000.0, 500.0, "ha", false),
                LyricsPlusSyllableDto(1500.0, null, "ro", false),
            ),
            first.transliterationSyllabus,
        )
    }

    @Test
    fun readsMinimalLineWithStringTranslationAndLineLevelBackground() {
        val second = assertNotNull(parseLyricsPlusLines(json(FULL_BODY)))[1]

        assertEquals(5000.5, second.timeMs)
        assertNull(second.durationMs)
        assertNull(second.singer)
        assertEquals(true, second.isBackground)
        assertEquals(emptyList(), second.syllabus)
        assertEquals("Baris biasa", second.translation)
        assertEquals("", second.transliteration)
        assertEquals(emptyList(), second.transliterationSyllabus)
    }

    @Test
    fun skipsMalformedEntriesAndSyllables() {
        val body =
            """{"lyrics":[1,"x",{"time":"1000","text":"a"},{"time":null},{"text":"no time"},""" +
                """{"time":2000,"text":5,"syllabus":[{"time":2000,"text":"ok"},{"time":"x","text":"bad"},""" +
                """{"text":"notime"},{"time":2100},3,{"time":2200,"text":""}]}]}"""

        val lines = assertNotNull(parseLyricsPlusLines(json(body)))

        assertEquals(1, lines.size)
        assertEquals(2000.0, lines[0].timeMs)
        assertEquals("", lines[0].text) // `text` bukan string = kosong
        assertEquals(listOf("ok", ""), lines[0].syllabus.map { it.text })
        assertEquals(listOf(2000.0, 2200.0), lines[0].syllabus.map { it.timeMs })
    }

    @Test
    fun emptySingerAndStringBooleanAreIgnored() {
        val body = """{"lyrics":[{"time":1,"text":"a","element":{"singer":""},"isBackground":"true"}]}"""

        val line = assertNotNull(parseLyricsPlusLines(json(body)))[0]

        assertNull(line.singer)
        assertEquals(false, line.isBackground)
    }

    @Test
    fun transliterationAsPlainStringAndTranslationObjectWithoutText() {
        val body = """{"lyrics":[{"time":1,"text":"a","transliteration":"abc","translation":{"lang":"x"}}]}"""

        val line = assertNotNull(parseLyricsPlusLines(json(body)))[0]

        assertEquals("abc", line.transliteration)
        assertEquals(emptyList(), line.transliterationSyllabus)
        assertEquals("", line.translation)
    }

    @Test
    fun unusableBodiesGiveNull() {
        assertNull(parseLyricsPlusLines(null))
        assertNull(parseLyricsPlusLines(json("[1]")))
        assertNull(parseLyricsPlusLines(json("\"lyrics\"")))
        assertNull(parseLyricsPlusLines(json("""{"lyrics":{}}""")))
        assertNull(parseLyricsPlusLines(json("""{"lyrics":[]}""")))
        assertNull(parseLyricsPlusLines(json("""{"lyrics":[1,{}]}""")))
        assertNull(parseLyricsPlusLines(json("""{"nothing":1}""")))
    }

    // ---- BetterLyrics ----

    @Test
    fun betterLyricsTtmlNeedsStringContainingTag() {
        assertEquals("<tt/>", parseBetterLyricsTtml(json("""{"ttml":"<tt/>"}""")))
        assertNull(parseBetterLyricsTtml(json("""{"ttml":"plain text"}""")))
        assertNull(parseBetterLyricsTtml(json("""{"ttml":5}""")))
        assertNull(parseBetterLyricsTtml(json("""{"other":"<tt/>"}""")))
        assertNull(parseBetterLyricsTtml(json("[\"<tt/>\"]")))
        assertNull(parseBetterLyricsTtml(null))
    }

    // ---- Binimum ----

    @Test
    fun binimumPicksFirstHttpsUrlIgnoringCase() {
        val body =
            """{"total":3,"results":[{"lyricsUrl":"http://x.test/a"},{"lyricsUrl":5},{"timing_type":"Word"},""" +
                """null,"str",{"lyricsUrl":"HTTPS://cdn.test/b.ttml"},{"lyricsUrl":"https://cdn.test/c.ttml"}]}"""

        assertEquals("HTTPS://cdn.test/b.ttml", firstBinimumLyricsUrl(json(body)))
    }

    @Test
    fun binimumWithoutUsableUrlGivesNull() {
        assertNull(firstBinimumLyricsUrl(json("""{"results":[]}""")))
        assertNull(firstBinimumLyricsUrl(json("""{"results":[{"lyricsUrl":"http://x.test/a"}]}""")))
        assertNull(firstBinimumLyricsUrl(json("""{"results":"nope","error":"x"}""")))
        assertNull(firstBinimumLyricsUrl(json("[]")))
        assertNull(firstBinimumLyricsUrl(null))
    }

    // ---- ISRC ----

    @Test
    fun normalizeIsrcAcceptsDashesWhitespaceAndLowercase() {
        assertEquals("USRC17607839", normalizeIsrc("USRC17607839"))
        assertEquals("USRC17607839", normalizeIsrc("us-rc1-76-07839"))
        assertEquals("USRC17607839", normalizeIsrc("  usrc17607839\n"))
        assertEquals("GBAYE0601498", normalizeIsrc("gbaye0601498"))
    }

    @Test
    fun normalizeIsrcRejectsInvalidValues() {
        assertNull(normalizeIsrc(null))
        assertNull(normalizeIsrc(""))
        assertNull(normalizeIsrc("USRC1760783")) // 11 karakter
        assertNull(normalizeIsrc("USRC176078390")) // 13 karakter
        assertNull(normalizeIsrc("USRC1760783A")) // huruf di bagian angka
        assertNull(normalizeIsrc("1SRC17607839")) // kode negara bukan huruf
        assertNull(normalizeIsrc("USRC1760783٩")) // angka non-ASCII (JS `\d` hanya ASCII)
    }
}
