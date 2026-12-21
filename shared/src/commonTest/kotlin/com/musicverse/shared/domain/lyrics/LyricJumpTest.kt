package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals

class LyricJumpTest {
    @Test
    fun noOffsetStartsLeadInBeforeLine() = assertEquals(58.0, lyricJumpSeconds(60.0, 0.0))

    @Test
    fun positiveOffsetStartsEarlier() = assertEquals(56.5, lyricJumpSeconds(60.0, 1.5))

    @Test
    fun negativeOffsetStartsLater() = assertEquals(59.0, lyricJumpSeconds(60.0, -1.0))

    @Test
    fun neverNegative() {
        assertEquals(0.0, lyricJumpSeconds(1.0, 0.0))
        assertEquals(0.0, lyricJumpSeconds(5.0, 10.0))
    }

    @Test
    fun badNumbersFallBackSafely() {
        assertEquals(58.0, lyricJumpSeconds(60.0, Double.NaN))
        assertEquals(0.0, lyricJumpSeconds(Double.NaN, 0.0))
    }

    @Test
    fun jumpLandsOnLineAccordingToPlayerRule() {
                val start = lyricJumpSeconds(60.0, 3.0)
        assertEquals(55.0, start)
        val lines = listOf(LyricLine(60.0, "baris"))
        // Saat mulai baris belum aktif (ada jeda lead-in), dua detik kemudian baris itu aktif.
        assertEquals(-1, findActiveLine(lines, start + 3.0 + LEAD_S))
        assertEquals(0, findActiveLine(lines, start + LYRIC_JUMP_LEAD_IN_S + 3.0 + LEAD_S))
    }
}
