package com.musicverse.shared.domain.player.focus

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InterruptionResumerTest {
    private class FakeHost : InterruptionResumer.Host {
        var resolved = false
        var resolveOnResume = false
        var resumes = 0
        val holds = mutableListOf<Long>()
        var gaveUps = 0

        override fun isResolved(): Boolean = resolved

        override fun resume() {
            resumes++
            if (resolveOnResume) resolved = true
        }

        override fun holdWake(ms: Long) {
            holds += ms
        }

        override fun gaveUp() {
            gaveUps++
        }
    }

    private class Rig(
        scope: TestScope,
    ) {
        val probe = FakeActivityProbe()
        val host = FakeHost()
        val resumer = InterruptionResumer(scope.backgroundScope, { scope.testScheduler.currentTime }, probe, host)
    }

    @Test
    fun neverSeenBusyResumesAtEightSeconds() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            assertTrue(r.resumer.isWaiting)
            assertTrue(r.probe.watching)
            at(7_999)
            assertEquals(0, r.host.resumes)
            at(8_000)
            assertEquals(1, r.host.resumes)
        }

    @Test
    fun holdsWakeWhileQuietButNotReady() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            at(1_000)
            assertEquals(listOf(InterruptionTiming.WAKE_HOLD_MS), r.host.holds)
        }

    @Test
    fun busyThenQuietResumesTwoSecondsAfterQuietStarts() =
        runTest {
            val r = Rig(this)
            r.probe.quiet = false
            r.resumer.begin()
            at(3_500)
            r.probe.quiet = true
            at(5_999)
            assertEquals(0, r.host.resumes)
            at(6_000) // sepi terlihat pada 4000, siap pada 6000
            assertEquals(1, r.host.resumes)
        }

    @Test
    fun audioActivityChangeChecksImmediately() =
        runTest {
            val r = Rig(this)
            r.probe.quiet = false
            r.resumer.begin()
            at(1_000) // terlihat sibuk; pengecekan berikutnya 4000
            r.probe.quiet = true
            at(1_500)
            r.probe.fire() // app lain berhenti: periksa sekarang, sepi dimulai pada 1500
            at(3_499)
            assertEquals(0, r.host.resumes)
            at(3_500)
            assertEquals(1, r.host.resumes)
        }

    @Test
    fun resolvedByUserEndsWithoutResume() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            r.host.resolved = true
            at(1_000)
            assertFalse(r.resumer.isWaiting)
            assertFalse(r.probe.watching)
            at(60_000)
            assertEquals(0, r.host.resumes)
        }

    @Test
    fun resumeThatResolvesEndsAtOnce() =
        runTest {
            val r = Rig(this)
            r.host.resolveOnResume = true
            r.resumer.begin()
            at(8_000)
            assertEquals(1, r.host.resumes)
            assertFalse(r.resumer.isWaiting)
            assertFalse(r.probe.watching)
            at(60_000)
            assertEquals(1, r.host.resumes)
        }

    @Test
    fun resumeThatStaysUnresolvedKeepsWaitingAndRetries() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            at(8_000)
            assertEquals(1, r.host.resumes)
            assertTrue(r.resumer.isWaiting)
            at(11_000)
            assertEquals(2, r.host.resumes)
        }

    @Test
    fun givesUpAfter24Hours() =
        runTest {
            val r = Rig(this)
            r.probe.quiet = false
            r.resumer.begin()
            at(86_400_000)
            assertEquals(0, r.host.gaveUps)
            at(86_401_000) // pengecekan pertama setelah melewati batas
            assertEquals(1, r.host.gaveUps)
            assertFalse(r.resumer.isWaiting)
            assertEquals(0, r.host.resumes)
        }

    @Test
    fun disabledIgnoresBegin() =
        runTest {
            val r = Rig(this)
            r.resumer.setEnabled(false)
            r.resumer.begin()
            assertFalse(r.resumer.isWaiting)
            assertEquals(0, r.probe.startCount)
            at(60_000)
            assertEquals(0, r.host.resumes)
        }

    @Test
    fun disablingCancelsAWaitInProgress() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            r.resumer.setEnabled(false)
            assertFalse(r.resumer.isWaiting)
            assertFalse(r.probe.watching)
            at(60_000)
            assertEquals(0, r.host.resumes)
        }

    @Test
    fun beginTwiceStartsOneWait() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            r.resumer.begin()
            assertEquals(1, r.probe.startCount)
        }

    @Test
    fun canBeginAgainAfterEnd() =
        runTest {
            val r = Rig(this)
            r.resumer.begin()
            r.resumer.end()
            assertFalse(r.resumer.isWaiting)
            at(1_000)
            r.resumer.begin()
            assertTrue(r.resumer.isWaiting)
            at(1_000 + 8_000)
            assertEquals(1, r.host.resumes)
        }
}
