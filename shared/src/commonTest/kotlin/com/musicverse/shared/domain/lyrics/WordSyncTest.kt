package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Angka dari `utils/wordSync.ts` legacy (`17-1-golden.mjs`), dicocokkan di `17-1-lyrics-mirror.py`. */
class WordSyncTest {
    private val delta = 1e-9

    @Test
    fun realWordTimingIsUsedAsIs() {
        val line = LyricLine(3.0, "x", words = listOf(LyricWord(3.0, 3.5, "x")))
        val timed = wordsFor(line, 9.0)
        assertFalse(timed.estimated)
        assertEquals(line.words, timed.words)
        assertTrue(line.hasRealWordTiming)
    }

    @Test
    fun plainLineIsEstimatedByLetterWeightInsideSingingSpan() {
        val timed = wordsFor(LyricLine(10.0, "Halo dunia kita semua"), nextTime = 16.0)
        assertTrue(timed.estimated)
        assertEquals(listOf("Halo ", "dunia ", "kita ", "semua"), timed.words.map { it.text })
        assertEquals(10.0, timed.words.first().time)
        assertEquals(10.668181818181818, timed.words[0].end, delta)
        assertEquals(11.47, timed.words[1].end, delta)
        assertEquals(12.940000000000001, timed.words.last().end, delta)
        // Monoton: akhir kata = awal kata berikutnya.
        timed.words.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.time, delta) }
    }

    @Test
    fun missingOrNotLaterNextTimeFallsBackToSixSecondGapAndSpanIsCapped() {
        listOf(null, 10.0).forEach {
            assertEquals(12.94, wordsFor(LyricLine(10.0, "Halo dunia kita semua"), it).words.last().end, delta)
        }
        // Jarak ke baris berikutnya 1 dtk membatasi rentang.
        assertEquals(11.0, wordsFor(LyricLine(10.0, "Halo dunia kita semua"), 11.0).words.last().end, delta)
        // Satu kata, jarak 20 dtk: rentang minimum 2 dtk.
        assertEquals(5.0, wordsFor(LyricLine(3.0, "satu"), 20.0).words.single().end, delta)
    }

    @Test
    fun longLineIsLimitedByCharacterEstimate() {
        val text = "Lagu yang panjang sekali barisnya untuk menguji batas atas rentang menyanyi"
        val last = wordsFor(LyricLine(100.0, text), 140.0).words.last()
        assertEquals("menyanyi", last.text)
        assertEquals(109.25657894736842, last.time, delta)
        assertEquals(110.5, last.end, delta)
    }

    @Test
    fun blankTextHasNoWordsAndIrregularSpacingIsSplit() {
        assertEquals(TimedWords(emptyList(), estimated = true), wordsFor(LyricLine(0.0, "   "), 5.0))
        val spaced = wordsFor(LyricLine(3.0, " a  b\tc "), 4.0)
        assertEquals(listOf("a ", "b ", "c"), spaced.words.map { it.text })
        assertEquals(3.3333333333333335, spaced.words[0].end, delta)
        assertEquals(4.0, spaced.words[2].end, delta)
    }

    @Test
    fun emptyWordsListMeansPlainLine() {
        val timed = wordsFor(LyricLine(3.0, "x", words = emptyList()), 9.0)
        assertTrue(timed.estimated)
        assertEquals(LyricWord(3.0, 5.0, "x"), timed.words.single())
    }

    private val words = listOf(LyricWord(1.0, 2.0, "a "), LyricWord(2.0, 3.0, "b "), LyricWord(3.0, 4.0, "c"))

    @Test
    fun activeWordIsLastStartedWord() {
        val got = listOf(0.0, 1.0, 1.5, 2.0, 3.99, 4.0, 10.0).map { activeWordIndex(words, it) }
        assertEquals(listOf(-1, 0, 0, 1, 2, 2, 2), got)
        assertEquals(-1, activeWordIndex(emptyList(), 5.0))
    }

    @Test
    fun fillGoesFromZeroToOneAndDegenerateWordsAreFullOnceStarted() {
        val got = listOf(0.0, 1.0, 1.25, 1.5, 2.0, 3.0).map { wordFill(words[0], it) }
        assertEquals(listOf(0.0, 0.0, 0.25, 0.5, 1.0, 1.0), got)
        assertEquals(0.0, wordFill(LyricWord(2.0, 2.0, "x"), 2.0))
        assertEquals(1.0, wordFill(LyricWord(2.0, 2.0, "x"), 2.1))
        assertEquals(1.0, wordFill(LyricWord(2.0, 1.0, "x"), 2.1))
    }
}
