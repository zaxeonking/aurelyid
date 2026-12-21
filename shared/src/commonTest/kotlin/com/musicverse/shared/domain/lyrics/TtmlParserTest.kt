package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EPS = 1e-9

private fun assertNear(
    expected: Double,
    actual: Double?,
) {
    assertTrue(actual != null && kotlin.math.abs(expected - actual) < EPS, "$expected != $actual")
}

private fun wrap(body: String): String =
    "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\">" +
        "<body><div>$body</div></body></tt>"

/**
 * Tes yang bisa dibaca orang untuk perilaku utama dan keputusan 17.3. Cakupan paritas luas (51 TTML, 39 jam,
 * 23 LyricsPlus, 22 `plausibleFor`) ada di `Lyrics173GoldenTest` yang dihasilkan dari kode legacy.
 */
class TtmlParserTest {
    @Test
    fun parseClockUnderstandsLegacyFormats() {
        assertNear(62.345, parseClock("1:02.345"))
        assertNear(62.345, parseClock("00:01:02.345"))
        assertNear(62.345, parseClock("62.345s"))
        assertNear(62.345, parseClock("62345ms"))
        assertNear(62.5, parseClock("62.5"))
        assertNear(62.5, parseClock("1:02,5"))
        assertNull(parseClock("abc"))
        assertNull(parseClock(null))
        assertNull(parseClock(""))
    }

    @Test
    fun wordLevelTtmlWithAgentsBackgroundAndEntities() {
        val lines =
            parseTtml(
                wrap(
                    "<p begin=\"0:10.000\" end=\"0:12.000\" ttm:agent=\"v1\">" +
                        "<span begin=\"0:10.000\" end=\"0:10.500\">Hel</span>" +
                        "<span begin=\"0:10.500\" end=\"0:11.000\">lo</span> " +
                        "<span begin=\"0:11.200\" end=\"0:12.000\">world &amp; co</span>\n" +
                        "<span ttm:role=\"x-bg\"><span begin=\"0:11.500\" end=\"0:12.000\">(ooh)</span></span></p>" +
                        "<p begin=\"0:13.000\" end=\"0:15.000\" ttm:agent=\"v2\">Baris tanpa span</p>",
                ),
            )
        assertEquals(3, lines.size)
        assertEquals("Hello world & co", lines[0].text)
        assertEquals("v1", lines[0].agent)
        assertEquals(listOf("Hel", "lo ", "world & co"), lines[0].words.map { it.text })
        assertNear(10.0, lines[0].words[0].time)
        assertTrue(lines[1].background)
        assertEquals("ooh", lines[1].text)
        assertEquals("v1", lines[1].agent)
        assertEquals("Baris tanpa span", lines[2].text)
        assertTrue(lines[2].words.isEmpty())
        assertNear(13.0, lines[2].time)
    }

    @Test
    fun emptyAndHeadOnlyDocumentsGiveNoLines() {
        assertEquals(emptyList(), parseTtml(""))
        assertEquals(emptyList(), parseTtml("<tt><head><metadata/></head><body/></tt>"))
    }

    @Test
    fun agentKeepsItsOriginalCaseUnlikeLyricsPlus() {
        // T11: TTML menyimpan agent mentah; LyricsPlus menurunkan huruf `singer` (lihat LyricsMapperTest).
        val lines = parseTtml(wrap("<p begin=\"1.0s\" ttm:agent=\"V1\">x</p>"))
        assertEquals("V1", lines.single().agent)
    }

    @Test
    fun durAttributeAndRelativeParentTimesAreNotSupported() {
        // T11 (perilaku legacy yang dipertahankan): `dur` diabaikan, waktu anak tidak ditambah waktu induk.
        val dur = parseTtml(wrap("<p begin=\"1.0s\" dur=\"2.0s\">dur</p>")).single()
        assertNull(dur.end)
        val relative = "<tt><body><div begin=\"10s\"><p begin=\"1s\" end=\"2s\">x</p></div></body></tt>"
        val nested = parseTtml(relative).single()
        assertNear(1.0, nested.time)
        assertNear(2.0, nested.end)
    }

    @Test
    fun outOfRangeNumericEntityIsKeptAndTheRestStillParses() {
        // D17-11: legacy melempar RangeError dan membuang seluruh TTML; di sini hanya entitas itu yang dibiarkan.
        val lines = parseTtml(wrap("<p begin=\"1.0s\">a &#1114112; b</p><p begin=\"2.0s\">c</p>"))
        assertEquals(listOf("a &#1114112; b", "c"), lines.map { it.text })
    }

    @Test
    fun astralNumericEntityBecomesASurrogatePair() {
        val line = parseTtml(wrap("<p begin=\"1.0s\">&#x1F600;</p>")).single()
        assertEquals("\uD83D\uDE00", line.text)
    }

    @Test
    fun stableOrderKeepsEqualTimesInDocumentOrder() {
        val lines =
            parseTtml(
                wrap("<p begin=\"9.0s\">z</p><p begin=\"1.0s\">a</p><p begin=\"5.0s\">m</p><p begin=\"1.0s\">same</p>"),
            )
        assertEquals(listOf("a", "same", "m", "z"), lines.map { it.text })
    }
}
