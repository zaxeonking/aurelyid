package com.musicverse.shared.domain.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastDurationTest {
    @Test
    fun smallDriftOnLongEpisodeIsNotAClip() {
        // Dulu: selisih > 1,5 dtk = "klip" sehingga episode utuh tidak bisa diputar.
        assertTrue(isLikelyClip(2_700.0, 2_760.0))
        assertFalse(isLikelyPodcastClip(2_700.0, 2_760.0))
        assertNull(podcastDurationProblem(2_700.0, 2_760.0))
    }

    @Test
    fun trulyTruncatedEpisodeIsStillAClip() {
        assertTrue(isLikelyPodcastClip(300.0, 2_700.0))
        assertNotNull(podcastDurationProblem(300.0, 2_700.0))
        assertTrue(isLikelyPodcastClip(30.0, 200.0))
    }

    @Test
    fun fitUsesPercentageTolerance() {
        assertEquals(1.0, podcastDurationFit(2_760.0, 2_700.0))
        assertEquals(0.5, podcastDurationFit(2_900.0, 2_700.0))
        assertEquals(0.0, podcastDurationFit(3_600.0, 2_700.0))
        assertNull(podcastDurationFit(null, 2_700.0))
    }
}
