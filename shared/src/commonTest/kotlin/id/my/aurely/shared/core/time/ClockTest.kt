package id.my.aurely.shared.core.time

import kotlin.test.Test
import kotlin.test.assertTrue

class ClockTest {
    @Test
    fun systemClockReturnsPlausibleEpochMillis() {
        assertTrue(systemClock().nowMs() > 1_700_000_000_000L)
    }
}
