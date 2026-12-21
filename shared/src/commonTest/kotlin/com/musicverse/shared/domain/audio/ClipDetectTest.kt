package com.musicverse.shared.domain.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Angka dari cermin Python `16-rules-mirror.py` (algoritma `clipDetect.ts`). */
class ClipDetectTest {
    @Test
    fun shortAudioFarFromExpectedIsAClip() {
        assertTrue(isLikelyClip(30.0, 200.0))
    }

    @Test
    fun halfLengthIsAClipByTheStrictRule() {
        assertTrue(isLikelyClip(100.0, 200.0))
        assertTrue(isLikelyClip(180.0, 200.0))
    }

    @Test
    fun withinStrictToleranceIsNotAClip() {
        assertFalse(isLikelyClip(199.0, 200.0))
    }

    @Test
    fun unknownOrInvalidDurationIsNeverAClip() {
        assertFalse(isLikelyClip(null, 200.0))
        assertFalse(isLikelyClip(200.0, null))
        assertFalse(isLikelyClip(0.0, 200.0))
        assertFalse(isLikelyClip(Double.NaN, 200.0))
    }

    @Test
    fun strictAcceptsUpToOnePointFiveSecondsEitherWay() {
        assertNull(strictDurationProblem(200.0, 200.0))
        assertNull(strictDurationProblem(201.4, 200.0))
        assertNull(strictDurationProblem(198.5, 200.0))
    }

    @Test
    fun strictRejectsLongerAndShorterWithRoundedNumbers() {
        assertEquals(
            "Audio length (202 s) differs by 2 s from the playlist song (200 s).",
            strictDurationProblem(201.6, 200.0),
        )
        assertEquals(
            "Audio length (180 s) differs by 20 s from the playlist song (200 s).",
            strictDurationProblem(180.0, 200.0),
        )
    }

    @Test
    fun strictUnreadableIsAProblemAndUnknownExpectedFallsBackToSixtySeconds() {
        assertEquals("The file duration cannot be read.", strictDurationProblem(null, 200.0))
        assertEquals("The file is only 50 s long, likely a preview clip.", strictDurationProblem(50.0, null))
        assertEquals("The file is only 60 s long, likely a preview clip.", strictDurationProblem(60.0, null))
        assertNull(strictDurationProblem(61.0, null))
    }

    @Test
    fun durationFitBuckets() {
        assertEquals(1.0, durationFit(200.0, 201.5))
        assertEquals(0.5, durationFit(200.0, 205.0))
        assertEquals(0.0, durationFit(200.0, 205.1))
        assertNull(durationFit(null, 5.0))
        assertNull(durationFit(0.0, 5.0))
    }
}
