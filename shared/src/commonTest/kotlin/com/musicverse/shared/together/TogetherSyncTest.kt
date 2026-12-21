package com.musicverse.shared.together

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TogetherSyncTest {
    private fun track(
        id: String = "t1",
        dur: Int? = 200,
    ) = TogetherTrack(id, "J", "A", "", dur, null, null, null)

    private fun state(
        seq: Long = 1,
        track: TogetherTrack? = track(),
        playing: Boolean = true,
        posMs: Long = 10_000,
        serverMs: Long? = 50_000,
        queue: List<TogetherTrack>? = null,
    ) = TogetherState(seq = seq, track = track, playing = playing, posMs = posMs, queue = queue, serverMs = serverMs)

    // ---------- posisi target ----------

    @Test
    fun playingTargetAdvancesWithServerTime() {
        // host di 10 dtk saat server = 50.000; sekarang server = 52.500 -> 12,5 dtk
        assertEquals(12_500, targetPositionMs(state(), serverNowMs = 52_500))
    }

    @Test
    fun pausedTargetDoesNotAdvance() {
        assertEquals(10_000, targetPositionMs(state(playing = false), serverNowMs = 99_000))
    }

    @Test
    fun negativeElapsedIsTreatedAsZero() {
        // jam server perkiraan tertinggal dari stempel (galat kecil): jangan mundur dari posisi host
        assertEquals(10_000, targetPositionMs(state(), serverNowMs = 49_000))
    }

    @Test
    fun targetIsClampedToDuration() {
        assertEquals(200_000, targetPositionMs(state(posMs = 199_000), serverNowMs = 80_000))
    }

    @Test
    fun missingDurationOrStampStillWorks() {
        assertEquals(15_000, targetPositionMs(state(track = track(dur = null)), serverNowMs = 55_000))
        assertEquals(10_000, targetPositionMs(state(serverMs = null), serverNowMs = 99_000))
    }

    // ---------- seq ----------

    @Test
    fun onlyNewerSeqIsAccepted() {
        assertTrue(acceptSeq(null, 0))
        assertTrue(acceptSeq(4, 5))
        assertFalse(acceptSeq(5, 5))
        assertFalse(acceptSeq(5, 3))
    }

    // ---------- koreksi drift ----------

    @Test
    fun smallDriftIsIgnored() {
        val c = DriftCorrector()
        assertEquals(SyncDecision.InSync, c.decide(localPosMs = 10_200, targetMs = 10_000, nowMonoMs = 0))
        assertEquals(SyncDecision.InSync, c.decide(localPosMs = 9_800, targetMs = 10_000, nowMonoMs = 0))
    }

    @Test
    fun bigDriftSeeksToTarget() {
        val c = DriftCorrector()
        assertEquals(SyncDecision.Seek(10_000), c.decide(localPosMs = 11_000, targetMs = 10_000, nowMonoMs = 0))
        assertEquals(SyncDecision.Seek(10_000), DriftCorrector().decide(8_000, 10_000, 0)) // tertinggal juga dikoreksi
    }

    @Test
    fun correctionsAreRateLimitedUnlessImmediate() {
        val c = DriftCorrector(minGapMs = 3_000)
        assertEquals(SyncDecision.Seek(10_000), c.decide(12_000, 10_000, nowMonoMs = 1_000))
        assertEquals(SyncDecision.Wait, c.decide(12_000, 10_000, nowMonoMs = 2_000))
        assertEquals(SyncDecision.Seek(10_000), c.decide(12_000, 10_000, nowMonoMs = 4_000))
        // host baru saja geser: lewati jeda
        assertEquals(SyncDecision.Seek(30_000), c.decide(12_000, 30_000, nowMonoMs = 4_100, immediate = true))
    }

    @Test
    fun resetClearsCorrectionHistory() {
        val c = DriftCorrector(minGapMs = 3_000)
        c.decide(12_000, 10_000, 1_000)
        c.reset()
        assertEquals(SyncDecision.Seek(10_000), c.decide(12_000, 10_000, 1_500))
    }

    // ---------- langkah tamu ----------

    @Test
    fun firstStateLoadsTrack() {
        assertEquals(listOf(GuestStep.LoadTrack), guestStepsFor(null, state()))
    }

    @Test
    fun differentTrackLoadsTrack() {
        assertEquals(listOf(GuestStep.LoadTrack), guestStepsFor(state(), state(seq = 2, track = track("t2"))))
    }

    @Test
    fun noTrackStopsOnlyIfSomethingWasPlaying() {
        assertEquals(listOf(GuestStep.Stop), guestStepsFor(state(), state(track = null)))
        assertEquals(emptyList(), guestStepsFor(null, state(track = null)))
        assertEquals(emptyList(), guestStepsFor(state(track = null), state(track = null)))
    }

    @Test
    fun pauseThenSeekCheck() {
        assertEquals(listOf(GuestStep.Pause, GuestStep.SeekCheck), guestStepsFor(state(), state(seq = 2, playing = false)))
    }

    @Test
    fun seekCheckThenResume() {
        assertEquals(
            listOf(GuestStep.SeekCheck, GuestStep.Resume),
            guestStepsFor(state(playing = false), state(seq = 2, playing = true)),
        )
    }

    @Test
    fun sameTrackAndStateOnlyChecksDrift() {
        assertEquals(listOf(GuestStep.SeekCheck), guestStepsFor(state(), state(seq = 2, posMs = 99_000)))
    }

    @Test
    fun queueChangeWithoutNewTrackUpdatesQueue() {
        val a = track("a")
        val b = track("b")
        val prev = state(track = a, queue = listOf(a))
        val next = state(seq = 2, track = a, queue = listOf(a, b))
        assertEquals(listOf(GuestStep.SeekCheck, GuestStep.UpdateQueue), guestStepsFor(prev, next))
        // antrean sama persis: tidak perlu UpdateQueue
        assertEquals(listOf(GuestStep.SeekCheck), guestStepsFor(next, next.copy(seq = 3)))
    }

    @Test
    fun autoResyncDelayDoublesAndCaps() {
        assertEquals(2_000L, autoResyncDelayMs(0, 2_000L))
        assertEquals(4_000L, autoResyncDelayMs(1, 2_000L))
        assertEquals(8_000L, autoResyncDelayMs(2, 2_000L))
        assertEquals(16_000L, autoResyncDelayMs(3, 2_000L))
        assertEquals(16_000L, autoResyncDelayMs(9, 2_000L))
        assertEquals(2_000L, autoResyncDelayMs(-1, 2_000L))
    }

    // ---------- cap jam host (kompensasi latency naik host) ----------

    @Test
    fun hostStampIsUsedWhenSaneAndOlderThanServerStamp() {
        // posisi 10 dtk benar pada jam server 49.800 (host); server baru menerimanya di 50.000 (latency naik 200 ms)
        val s = state().copy(hostMs = 49_800)
        assertEquals(49_800L, stampOf(s))
        assertEquals(12_700, targetPositionMs(s, serverNowMs = 52_500))
    }

    @Test
    fun hostStampIsIgnoredWhenNewerThanServerOrTooOld() {
        assertEquals(50_000L, stampOf(state().copy(hostMs = 50_500))) // host "dari masa depan": jamnya tak dipercaya
        assertEquals(50_000L, stampOf(state().copy(hostMs = 46_000))) // lebih dari 3 dtk lebih tua
        assertEquals(50_000L, stampOf(state())) // host lama tanpa cap
        assertEquals(null, stampOf(state(serverMs = null).copy(hostMs = 49_000)))
    }

    // ---------- nudge proporsional ----------

    private fun assertFactor(
        expected: Float,
        actual: Float,
    ) = assertTrue(kotlin.math.abs(expected - actual) < 0.0001f, "diharapkan $expected, dapat $actual")

    @Test
    fun nudgeDoesNothingBelowStartThreshold() {
        assertFactor(1f, DriftNudger().factorFor(30))
        assertFactor(1f, DriftNudger().factorFor(-49))
    }

    @Test
    fun nudgeIsProportionalAndCappedAtOneAndAHalfPercent() {
        assertFactor(0.995f, DriftNudger().factorFor(60)) // tamu di depan: melambat
        assertFactor(1.0075f, DriftNudger().factorFor(-100)) // tertinggal: mempercepat
        assertFactor(0.985f, DriftNudger().factorFor(400)) // dijepit 1,5%
        assertFactor(1.015f, DriftNudger().factorFor(-740))
    }

    @Test
    fun nudgeHasHysteresisAndLeavesSeekToCorrector() {
        val n = DriftNudger()
        assertFactor(0.995f, n.factorFor(60)) // mulai
        assertFactor(0.9975f, n.factorFor(30)) // masih aktif (di atas ambang berhenti)
        assertFactor(1f, n.factorFor(10)) // berhenti
        assertFactor(1f, n.factorFor(30)) // belum cukup untuk mulai lagi
        assertFactor(1f, n.factorFor(SYNC_IGNORE_DRIFT_MS)) // seek yang menangani
    }

    @Test
    fun pausedGuestUsesTighterSeekThreshold() {
        val c = DriftCorrector()
        assertEquals(SyncDecision.InSync, c.decide(10_000, 10_300, 0, immediate = true)) // bawaan: 300 ms dibiarkan
        assertEquals(SyncDecision.Seek(10_300), c.decide(10_000, 10_300, 0, immediate = true, thresholdMs = 150))
        assertEquals(SyncDecision.InSync, c.decide(10_000, 10_100, 0, immediate = true, thresholdMs = 150))
    }
}
