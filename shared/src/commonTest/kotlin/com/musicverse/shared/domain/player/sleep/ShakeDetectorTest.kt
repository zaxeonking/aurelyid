package com.musicverse.shared.domain.player.sleep

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShakeDetectorTest {
    private val still = 9.8f
    private val jolt = 35f

    @Test
    fun restingPhoneNeverTriggers() {
        val d = ShakeDetector()
        for (t in 0L..5_000L step 20) assertFalse(d.onSample(0f, 0f, still, t))
    }

    @Test
    fun threeStrongJoltsInWindowTrigger() {
        val d = ShakeDetector()
        assertFalse(d.onSample(jolt, 0f, 0f, 0))
        assertFalse(d.onSample(-jolt, 0f, 0f, 200))
        assertTrue(d.onSample(jolt, 0f, 0f, 400))
    }

    @Test
    fun joltsTooFarApartDoNotCount() {
        val d = ShakeDetector()
        assertFalse(d.onSample(jolt, 0f, 0f, 0))
        assertFalse(d.onSample(-jolt, 0f, 0f, 600))
        assertFalse(d.onSample(jolt, 0f, 0f, 1_200))
    }

    @Test
    fun samplesInsideOneJoltCountOnce() {
        val d = ShakeDetector()
        var hits = 0
        for (t in 0L..100L step 10) if (d.onSample(jolt, 0f, 0f, t)) hits++
        assertEquals(0, hits)
    }

    @Test
    fun cooldownBlocksImmediateSecondTrigger() {
        val d = ShakeDetector()
        d.onSample(jolt, 0f, 0f, 0)
        d.onSample(-jolt, 0f, 0f, 200)
        assertTrue(d.onSample(jolt, 0f, 0f, 400))
        assertFalse(d.onSample(-jolt, 0f, 0f, 600))
        assertFalse(d.onSample(jolt, 0f, 0f, 800))
        assertFalse(d.onSample(-jolt, 0f, 0f, 1_000))
    }
}
