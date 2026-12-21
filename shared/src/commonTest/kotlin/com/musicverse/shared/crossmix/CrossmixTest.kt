package com.musicverse.shared.crossmix

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrossmixTest {
    // 60 dtk, 120 BPM (klik tiap 50 hop), 6 dtk terakhir pelan.
    private val clicks = FloatArray(6_000) {
        val level = if (it < 5_400) 1f else 0.1f
        if (it % 50 < 5) level else level * 0.5f
    }

    @Test
    fun findsTempoAndOutro() {
        val a = CrossmixAnalysis.analyze(clicks, 0.01)
        assertEquals(120.0, a.bpm!!, 2.0)
        assertEquals(54.0, a.outroStartS, 1.0)
    }

    @Test
    fun flatSignalHasNoTempo() {
        assertNull(CrossmixAnalysis.analyze(FloatArray(3_000) { 0.5f }, 0.01).bpm)
    }

    @Test
    fun plansOnBeatsWhenTempoMatches() {
        val a = TrackAnalysis(200.0, 120.0, 0.0, 0.0, 190.0)
        val p = CrossmixPlanner.plan(a, a.copy(bpm = 60.0))
        assertTrue(p.beatMatched)
        assertEquals(8.0, p.lengthS, 0.001)
        assertEquals(192.0, p.startS, 0.001)
        assertEquals(FadeCurve.SilkBlend, p.curve)
    }

    @Test
    fun abruptEndingUsesShortEqualPower() {
        val p = CrossmixPlanner.plan(TrackAnalysis(200.0, null, 0.0, 0.0, 200.0), null)
        assertEquals(2.0, p.lengthS, 0.001)
        assertEquals(FadeCurve.EqualPower, p.curve)
    }
}
