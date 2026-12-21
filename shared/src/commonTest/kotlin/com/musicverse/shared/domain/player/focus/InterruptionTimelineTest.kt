package com.musicverse.shared.domain.player.focus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Logika waktu murni `InterruptionResumer` (angka dari `InterruptionResumer.java` legacy). */
class InterruptionTimelineTest {
    private fun step(
        w: WaitState,
        now: Long,
        quiet: Boolean,
        resolved: Boolean = false,
    ): InterruptionVerdict.Continue =
        assertIs<InterruptionVerdict.Continue>(evaluateInterruption(w, now, quiet, resolved))

    @Test
    fun resolvedEndsBeforeAnythingElse() {
        val w = WaitState(since = 0)
        assertEquals(InterruptionVerdict.Resolved, evaluateInterruption(w, 1_000, quiet = true, resolved = true))
        // Selesai menang atas batas 24 jam.
        val late = InterruptionTiming.GIVE_UP_MS + 5
        assertEquals(InterruptionVerdict.Resolved, evaluateInterruption(w, late, quiet = true, resolved = true))
    }

    @Test
    fun neverBusyResumesOnlyAfterNoSignalWindow() {
        var w = WaitState(since = 0)
        for (now in listOf(1_000L, 2_000L, 7_000L)) {
            val v = step(w, now, quiet = true)
            assertFalse(v.resume, "belum boleh di $now")
            assertEquals(1_000L, v.nextCheckMs)
            assertEquals(InterruptionTiming.WAKE_HOLD_MS, v.holdWakeMs)
            w = v.next
        }
        val v = step(w, 8_000, quiet = true)
        assertTrue(v.resume)
        assertNull(v.holdWakeMs)
        assertEquals(InterruptionTiming.POLL_MS, v.nextCheckMs)
    }

    @Test
    fun busyThenQuietNeedsTwoQuietSeconds() {
        var w = WaitState(since = 0)
        var v = step(w, 1_000, quiet = false)
        assertFalse(v.resume)
        assertTrue(v.next.sawBusy)
        assertNull(v.next.quietSince)
        assertNull(v.holdWakeMs)
        assertEquals(InterruptionTiming.POLL_MS, v.nextCheckMs)
        w = v.next

        v = step(w, 4_000, quiet = true) // mulai sepi
        assertFalse(v.resume)
        assertEquals(4_000L, v.next.quietSince)
        w = v.next
        v = step(w, 5_999, quiet = true)
        assertFalse(v.resume)
        w = v.next
        v = step(w, 6_000, quiet = true)
        assertTrue(v.resume)
    }

    @Test
    fun noisyAgainResetsTheQuietWindow() {
        var w = WaitState(since = 0)
        w = step(w, 1_000, quiet = false).next
        w = step(w, 2_000, quiet = true).next // sepi sejak 2000
        w = step(w, 3_000, quiet = false).next // sibuk lagi: hitungan sepi dibuang
        assertNull(w.quietSince)
        w = step(w, 4_000, quiet = true).next // sepi sejak 4000
        val notYet = step(w, 5_000, quiet = true)
        assertFalse(notYet.resume)
        assertTrue(step(notYet.next, 6_000, quiet = true).resume)
    }

    @Test
    fun afterResumeAttemptKeepsWaitingAndRetries() {
        var w = WaitState(since = 0)
        w = step(w, 1_000, quiet = false).next
        w = step(w, 2_000, quiet = true).next
        val first = step(w, 4_000, quiet = true)
        assertTrue(first.resume)
        assertEquals(4_000L, first.next.quietSince) // hitungan sepi dimulai lagi
        val second = step(first.next, 7_000, quiet = true) // POLL_MS kemudian: sudah >= 2 dtk
        assertTrue(second.resume)
    }

    @Test
    fun noisyNeverResumes() {
        var w = WaitState(since = 0)
        var now = 1_000L
        repeat(100) {
            val v = step(w, now, quiet = false)
            assertFalse(v.resume)
            w = v.next
            now += InterruptionTiming.POLL_MS
        }
    }

    @Test
    fun giveUpIsStrictlyAfter24Hours() {
        val w = WaitState(since = 1_000)
        val edge = 1_000 + InterruptionTiming.GIVE_UP_MS
        assertIs<InterruptionVerdict.Continue>(evaluateInterruption(w, edge, quiet = false, resolved = false))
        assertEquals(InterruptionVerdict.GiveUp, evaluateInterruption(w, edge + 1, quiet = false, resolved = false))
    }
}
