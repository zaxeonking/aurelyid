package com.musicverse.shared.core.time

import kotlin.test.Test
import kotlin.test.assertTrue

class ClockTest {
    @Test
    fun systemClockReturnsPlausibleEpochMillis() {
        // 1_700_000_000_000 ms = November 2023; jam sistem harus lebih baru dari itu.
        assertTrue(systemClock().nowMs() > 1_700_000_000_000L)
    }
}
