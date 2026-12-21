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

/** Angka dari kode LEGACY (`utils/lrc.ts`) lewat `17-1-golden.mjs`; algoritmanya dicocokkan di `17-1-lyrics-mirror.py` (170 kasus). */
class LrcParserTest {
    @Test
    fun plainLrcSortsRepeatsAndSkipsMetadata() {
        val lines = parseLrc("[ar:X]\n[00:12.50]Halo dunia\n[00:10.00]Awal\n[00:20.00]\n[01:05.5][01:30.25]Ulang")
        assertEquals(listOf("Awal", "Halo dunia", "", "Ulang", "Ulang"), lines.map { it.text })
        assertEquals(listOf(10.0, 12.5, 20.0, 65.5, 90.25), lines.map { it.time })
        // Teks kosong (jeda instrumental) tetap ada; baris terakhir tidak punya akhir.
        assertEquals(listOf<Double?>(12.5, 20.0, 65.5, 90.25, null), lines.map { it.end })
        assertTrue(lines.all { it.words.isEmpty() && it.agent == null })
    }

    @Test
    fun elrcGivesWordsAndCleanText() {
        val lines = parseLrc("[00:12.00]<00:12.00>Halo <00:12.50>dunia<00:13.00>\n[00:14.00]Baris dua")
        assertEquals("Halo dunia", lines[0].text)
        assertEquals(listOf(LyricWord(12.0, 12.5, "Halo "), LyricWord(12.5, 13.0, "dunia")), lines[0].words)
        assertEquals(13.0, lines[0].end)
        assertNull(lines[1].end)
    }

    @Test
    fun elrcWithoutClosingTagEndsLastWordAtNextLine() {
        val lines = parseLrc("[00:12.00]<00:12.00>Halo <00:12.50>dunia\n[00:15.00]Next")
        assertEquals(LyricWord(12.5, 15.0, "dunia"), lines[0].words[1])
        assertEquals(15.0, lines[0].end)
    }

    @Test
    fun lastWordWithoutAnyEndGetsHalfSecond() {
        val lines = parseLrc("[00:01.00]<00:01.00>a<00:01.20>b")
        assertEquals(LyricWord(1.2, 1.7, "b"), lines[0].words[1])
        assertNear(1.7, lines[0].end)
    }

    @Test
    fun consecutiveTagsAreOnlyTimeMarks() {
        val lines = parseLrc("[00:01.00]<00:01.00><00:01.00>x<00:01.20>")
        assertEquals(listOf(LyricWord(1.0, 1.2, "x")), lines.single().words)
        assertEquals(listOf(LyricWord(1.5, 2.0, "a")), parseWordTags("<00:01.00><00:01.50>a<00:02.00>"))
        assertEquals(listOf(LyricWord(1.0, 1.0, "y")), parseWordTags("x<00:01.00>y"))
        assertEquals(listOf(LyricWord(62.3, 62.3, "z")), parseWordTags("<01:02.3>z"))
    }

    @Test
    fun agentPrefixBecomesLowercaseAgent() {
        val lines = parseLrc("[00:05.00]v1: Satu\n[00:06.00]V2:Dua\n[00:07.00]v10 :  Tiga")
        assertEquals(listOf("Satu", "Dua", "Tiga"), lines.map { it.text })
        assertEquals(listOf<String?>("v1", "v2", "v10"), lines.map { it.agent })
    }

    @Test
    fun positiveOffsetMovesLyricsEarlierAndShiftsWords() {
        val lines = parseLrc("[offset: 500]\n[00:10.00]A\n[00:12.00]<00:12.00>b <00:12.50>c<00:13.00>")
        assertEquals(9.5, lines[0].time)
        assertEquals(11.5, lines[1].time)
        assertEquals(listOf(LyricWord(11.5, 12.0, "b "), LyricWord(12.0, 12.5, "c")), lines[1].words)
    }

    @Test
    fun negativeOffsetAndOffsetTagBeforeOrAfterBothApply() {
        assertEquals(10.25, parseLrc("[offset:-250]\n[00:10.00]A").single().time)
        val late = parseLrc("[00:00.10]<00:00.10>x<00:00.30>\n[offset:200]").single()
        assertNear(-0.1, late.time)
    }

    @Test
    fun repeatedLineWithWordsShiftsWordsByStampDelta() {
        val lines = parseLrc("[00:30.00][00:40.00]<00:30.00>Ulang <00:30.50>kata<00:31.00>")
        assertEquals(listOf(30.0, 40.0), lines.map { it.time })
        assertEquals(LyricWord(40.0, 40.5, "Ulang "), lines[1].words[0])
        assertEquals(41.0, lines[1].end)
    }

    @Test
    fun whitespaceIsCollapsedAndTrimmedLikeJs() {
        val lines = parseLrc("[00:10.00]  banyak   spasi\t di sini  \r\n[00:11.00]\r\n[00:12.00]akhir")
        assertEquals(listOf("banyak spasi di sini", "", "akhir"), lines.map { it.text })
        assertEquals("nbsp ideo tail", parseLrc("[00:10.00]\u00a0nbsp\u3000ideo \ufefftail").single().text)
    }

    @Test
    fun stampFormats() {
        val lines = parseLrc("[1:05]menit satu digit\n[001:05.123]tiga digit\n[00:10:50]titik dua")
        assertEquals(listOf("titik dua", "menit satu digit", "tiga digit"), lines.map { it.text })
        assertEquals(10.5, lines[0].time)
        assertEquals(65.0, lines[1].time)
        assertNear(65.123, lines[2].time)
    }

    @Test
    fun stampInTheMiddleIsTakenAsStampAndTextAfterLastStampWins() {
        val lines = parseLrc("[00:10.00]Baris [00:11.00] tengah")
        assertEquals(listOf(10.0, 11.0), lines.map { it.time })
        assertEquals(listOf("tengah", "tengah"), lines.map { it.text })
    }

    @Test
    fun equalTimesKeepFileOrder() {
        val lines = parseLrc("[00:05.00][00:05.00]kembar\n[00:05.00]sama waktu")
        assertEquals(listOf("kembar", "kembar", "sama waktu"), lines.map { it.text })
        assertTrue(lines.all { it.end == null })
    }

    @Test
    fun wordTimedOutOfOrderIsKeptAsIs() {
        val line = parseLrc("[00:20.00]<00:20.00>a <00:19.00>b\n[00:25.00]x")[0]
        assertEquals(listOf(LyricWord(20.0, 20.5, "a "), LyricWord(19.0, 25.0, "b")), line.words)
        assertEquals(25.0, line.end)
    }

    @Test
    fun emptyOrStamplessInputGivesNoLines() {
        assertEquals(emptyList(), parseLrc(""))
        assertEquals(emptyList(), parseLrc("tanpa stempel sama sekali"))
    }

    @Test
    fun finalizeLinesDoesNotMutateItsInputAndKeepsSourceEnd() {
        val input =
            listOf(
                LyricLine(1.0, "a", end = 9.0),
                LyricLine(2.0, "b", words = listOf(LyricWord(2.0, 2.0, "b"))),
                LyricLine(5.0, "c"),
            )
        val out = finalizeLines(input)
        assertEquals(9.0, out[0].end)
        assertEquals(5.0, out[1].words[0].end)
        assertEquals(5.0, out[1].end)
        assertNull(out[2].end)
        assertEquals(2.0, input[1].words[0].end)
        assertNull(input[1].end)
    }

    @Test
    fun findActiveLineIsLastLineNotAfterTime() {
        val lines = parseLrc("[00:05.00]a\n[00:10.00]b\n[00:15.00]c")
        assertEquals(-1, findActiveLine(lines, 4.99))
        assertEquals(0, findActiveLine(lines, 5.0))
        assertEquals(0, findActiveLine(lines, 9.99))
        assertEquals(1, findActiveLine(lines, 10.0))
        assertEquals(2, findActiveLine(lines, 99.0))
        assertEquals(-1, findActiveLine(emptyList(), 5.0))
    }
}
