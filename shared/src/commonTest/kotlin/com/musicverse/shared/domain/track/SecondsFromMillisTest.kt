package com.musicverse.shared.domain.track

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Padanan `parseDuration(formatDurationMs(x))` legacy (Math.round: setengah naik). */
class SecondsFromMillisTest {
    @Test
    fun roundsHalfUpToSeconds() {
        assertEquals(1, secondsFromMillis(500.0))
        assertEquals(1, secondsFromMillis(1499.0))
        assertEquals(2, secondsFromMillis(1500.0))
        assertEquals(210, secondsFromMillis(210400.0))
        assertEquals(211, secondsFromMillis(210500.0))
        assertEquals(186, secondsFromMillis(185.6 * 1000))
        assertEquals(3725, secondsFromMillis(3_725_000.0))
    }

    @Test
    fun missingNonPositiveOrZeroAfterRoundingIsNull() {
        assertNull(secondsFromMillis(null))
        assertNull(secondsFromMillis(0.0))
        assertNull(secondsFromMillis(-1000.0))
        assertNull(secondsFromMillis(400.0))
        assertNull(secondsFromMillis(499.9))
        assertNull(secondsFromMillis(Double.NaN))
    }

    @Test
    fun beyondIntRangeIsNull() {
        assertNull(secondsFromMillis(3.0e15))
    }
}
