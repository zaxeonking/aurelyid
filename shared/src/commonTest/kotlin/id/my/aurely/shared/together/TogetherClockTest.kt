package id.my.aurely.shared.together

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TogetherClockTest {
    @Test
    fun symmetricLatencyGivesExactOffset() {
        val s = ClockSample(c0 = 1_000, c1 = 1_100, s = 5_050)
        assertEquals(100, s.rttMs)
        assertEquals(4_000, s.offsetMs)
    }

    @Test
    fun picksSampleWithSmallestRtt() {
        val clock = TogetherClock()
        assertTrue(clock.add(ClockSample(0, 800, 4_700)))
        assertTrue(clock.add(ClockSample(1_000, 1_040, 5_020)))
        assertTrue(clock.add(ClockSample(2_000, 2_500, 6_300)))
        assertEquals(40, clock.rttMs)
        assertEquals(4_000, clock.offsetMs)
    }

    @Test
    fun tieOnRttPrefersNewest() {
        val clock = TogetherClock()
        clock.add(ClockSample(0, 100, 4_050))
        clock.add(ClockSample(1_000, 1_100, 5_070))
        assertEquals(4_020, clock.offsetMs)
    }

    @Test
    fun rejectsImpossibleSamples() {
        val clock = TogetherClock(maxRttMs = 5_000)
        assertFalse(clock.add(ClockSample(c0 = 500, c1 = 400, s = 0)))
        assertFalse(clock.add(ClockSample(c0 = 0, c1 = 6_000, s = 3_000)))
        assertFalse(clock.isSynced)
        assertNull(clock.offsetMs)
        assertNull(clock.serverNow(123))
    }

    @Test
    fun serverNowAddsOffsetToMonotonicTime() {
        val clock = TogetherClock()
        clock.add(ClockSample(0, 20, 10_010))
        assertEquals(10_500, clock.serverNow(500))
    }

    @Test
    fun oldSamplesFallOutOfTheWindow() {
        val clock = TogetherClock(maxSamples = 2)
        clock.add(ClockSample(0, 10, 4_005))
        clock.add(ClockSample(100, 300, 4_300))
        clock.add(ClockSample(400, 700, 4_850))
        assertEquals(200, clock.rttMs)
    }

    @Test
    fun weakConnectionFlag() {
        val clock = TogetherClock()
        assertFalse(clock.isWeak)
        clock.add(ClockSample(0, 2_500, 1_250))
        assertTrue(clock.isWeak)
        clock.add(ClockSample(3_000, 3_100, 3_050))
        assertFalse(clock.isWeak)
    }

    @Test
    fun resetForgetsEverything() {
        val clock = TogetherClock()
        clock.add(ClockSample(0, 10, 100))
        clock.reset()
        assertFalse(clock.isSynced)
    }
}
