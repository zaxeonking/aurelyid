package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EngineGainTest {
    @Test
    fun duckAndFadeMultiplyAndNeverOverwriteEachOther() {
        val applied = mutableListOf<Float>()
        val gain = EngineGain { applied += it }
        gain.setDuck(0.2f)
        gain.setFade(0.5f)
        assertEquals(0.1f, gain.current, 0.0001f)
        gain.setDuck(1f)
        assertEquals(0.5f, applied.last(), 0.0001f)
        gain.setFade(1f)
        assertEquals(1f, applied.last(), 0.0001f)
    }

    @Test
    fun valuesAreClamped() {
        val gain = EngineGain {}
        gain.setDuck(5f)
        gain.setFade(-1f)
        assertEquals(0f, gain.current, 0f)
    }

    @Test
    fun muteSilencesAndUnmuteRestoresDuckAndFade() {
        val applied = mutableListOf<Float>()
        val gain = EngineGain { applied += it }
        gain.setDuck(0.5f)
        gain.setMuted(true)
        assertEquals(0f, applied.last(), 0f)
        gain.setFade(0.5f)
        assertEquals(0f, applied.last(), 0f)
        gain.setMuted(false)
        assertEquals(0.25f, applied.last(), 0.0001f)
    }

    @Test
    fun faderRampsLinearlyToZeroAndCancelRestores() =
        runTest {
            val applied = mutableListOf<Float>()
            val gain = EngineGain { applied += it }
            val clock =
                object : Clock {
                    override fun nowMs(): Long = testScheduler.currentTime
                }
            val fader = GainFader(backgroundScope, gain, clock, stepMs = 100)
            fader.fadeOut(1_000)
            runCurrent()
            advanceTimeBy(500)
            runCurrent()
            assertEquals(0.5f, gain.current, 0.11f)
            advanceTimeBy(600)
            runCurrent()
            assertEquals(0f, gain.current, 0.0001f)
            fader.cancel()
            assertEquals(1f, gain.current, 0.0001f)
            assertTrue(applied.zipWithNext().all { (a, b) -> b <= a || b == 1f })
        }
}
