package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrossfadeRampTest {
    @Test
    fun trackEndGainIsFullThenQuadratic() {
        assertEquals(1.0, trackEndGain(20.0), 1e-9)
        assertEquals(1.0, trackEndGain(8.0), 1e-9)
        assertEquals(0.25, trackEndGain(4.0), 1e-9)
        assertEquals(0.0, trackEndGain(0.0), 1e-9)
        assertEquals(0.0, trackEndGain(-1.0), 1e-9)
    }

    @Test
    fun fadeLengthRules() {
        assertEquals(5.0, fadeLengthS(5, 200.0), 1e-9)
        assertEquals(0.6, fadeLengthS(0, 200.0), 1e-9)
        assertEquals(3.0, fadeLengthS(12, 9.0), 1e-9) // lagu pendek: sepertiga
        assertEquals(0.5, fadeLengthS(0, 1.5), 1e-9)
    }

    @Test
    fun switchWindow() {
        assertEquals(5.0, switchAtRemainingS(5, 200.0), 1e-9)
        assertEquals(1.0, switchAtRemainingS(0, 200.0), 1e-9)
        assertEquals(0.5, switchAtRemainingS(0, 1.5), 1e-9)
        assertTrue(shouldStartSwitch(4.9, 5, 200.0))
        assertFalse(shouldStartSwitch(5.1, 5, 200.0))
        assertFalse(shouldStartSwitch(0.1, 5, 200.0))
        assertTrue(shouldStartSwitch(0.9, 0, 200.0))
        assertFalse(shouldStartSwitch(1.1, 0, 200.0))
    }

    @Test
    fun preloadStartsEarlierThanSwitch() {
        assertFalse(shouldPreload(60.0, 5, 200.0, 45.0))
        assertTrue(shouldPreload(50.0, 5, 200.0, 45.0))
        assertTrue(shouldPreload(5.0, 5, 200.0, 45.0))
        assertFalse(shouldPreload(0.1, 5, 200.0, 45.0))
    }

    @Test
    fun equalPowerGains() {
        val (o0, i0) = crossfadeGains(0.0)
        assertEquals(1.0, o0, 1e-9)
        assertEquals(0.0, i0, 1e-9)
        val (o1, i1) = crossfadeGains(1.0)
        assertEquals(0.0, o1, 1e-9)
        assertEquals(1.0, i1, 1e-9)
        val (om, im) = crossfadeGains(0.5)
        assertEquals(1.0, om * om + im * im, 1e-9)
        assertEquals(crossfadeGains(0.0), crossfadeGains(-3.0))
        assertEquals(crossfadeGains(1.0), crossfadeGains(9.0))
    }

    @Test
    fun progressFromRemaining() {
        assertEquals(0.0, fadeProgress(5.0, 5.0), 1e-9)
        assertEquals(0.5, fadeProgress(2.5, 5.0), 1e-9)
        assertEquals(1.0, fadeProgress(0.0, 5.0), 1e-9)
        assertEquals(1.0, fadeProgress(3.0, 0.0), 1e-9)
        assertEquals(0.0, fadeProgress(9.0, 5.0), 1e-9)
    }
}
