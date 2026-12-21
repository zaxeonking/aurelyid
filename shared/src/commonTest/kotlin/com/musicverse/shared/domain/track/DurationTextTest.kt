package com.musicverse.shared.domain.track

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Nilai ekspektasi diambil dengan menjalankan `parseDuration`/`formatTime` legacy (TS asli) di Node. */
class DurationTextTest {
    @Test
    fun parsesMinutesSecondsAndHours() {
        assertEquals(185, parseDurationSeconds("3:05"))
        assertEquals(3723, parseDurationSeconds("1:02:03"))
        assertEquals(600, parseDurationSeconds("10:00"))
        assertEquals(185, parseDurationSeconds(" 3:05 "))
    }

    @Test
    fun invalidOrZeroIsNull() {
        for (text in listOf("", "abc", "3", "1:2:3:4", "3:0x", "0:00", "-1:05", "3:05.5")) {
            assertNull(parseDurationSeconds(text), "harus null: '$text'")
        }
        assertNull(parseDurationSeconds(null))
    }

    @Test
    fun overflowIsNullInsteadOfWrapping() {
        // Legacy mengembalikan 5999999999940 (Number); domain memakai Int (O3), jadi null.
        assertNull(parseDurationSeconds("99999999999:00"))
    }

    @Test
    fun formatsLikeLegacy() {
        assertEquals("1:23", formatDuration(83.4))
        assertEquals("0:00", formatDuration(0.0))
        assertEquals("59:59", formatDuration(3599.9))
        assertEquals("60:00", formatDuration(3600.0))
        assertEquals("62:05", formatDuration(3725.0))
    }

    @Test
    fun formatInvalidIsZero() {
        assertEquals("0:00", formatDuration(-1.0))
        assertEquals("0:00", formatDuration(Double.NaN))
        assertEquals("0:00", formatDuration(Double.POSITIVE_INFINITY))
        assertEquals("0:00", formatDuration(null))
    }
}
