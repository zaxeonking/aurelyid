package com.musicverse.shared.domain.player.focus

import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.SystemEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AudioFocusControllerTest {
    private class Rig(
        scope: TestScope,
    ) {
        val port = FakeFocusPort()
        val probe = FakeActivityProbe()
        val events = mutableListOf<PlayerEvent>()
        val volumes = mutableListOf<Float>()
        val wakeHolds = mutableListOf<Long>()
        var gaveUps = 0

        /** Meniru mesin Fase 11: `AudioFocusLost` menandai gangguan, `AudioFocusGained` menghapusnya. */
        var interrupted = false

        val controller =
            AudioFocusController(
                scope = scope.backgroundScope,
                port = port,
                probe = probe,
                dispatch = {
                    events += it
                    if (it is SystemEvent.AudioFocusLost) interrupted = true
                    if (it == SystemEvent.AudioFocusGained) interrupted = false
                },
                isInterrupted = { interrupted },
                setEngineVolume = { volumes += it },
                elapsedMs = { scope.testScheduler.currentTime },
                onHoldWake = { wakeHolds += it },
                onGaveUp = { gaveUps++ },
            )
    }

    @Test
    fun acquireGrantedHoldsFocusAndAsksOnlyOnce() =
        runTest {
            val r = Rig(this)
            assertTrue(r.controller.acquireForPlayback())
            assertTrue(r.controller.acquireForPlayback())
            assertEquals(1, r.port.requests)
            assertTrue(r.events.isEmpty())
        }

    @Test
    fun acquireDeniedCountsAsTransientLossAndStartsWaiting() =
        runTest {
            val r = Rig(this)
            r.port.nextResult = FocusResult.Denied
            assertFalse(r.controller.acquireForPlayback())
            assertEquals(listOf<PlayerEvent>(SystemEvent.AudioFocusLost(transient = true)), r.events)
            assertTrue(r.controller.isWaitingForInterruption)
        }

    @Test
    fun deniedThenQuietRequestsAgainAndResumes() =
        runTest {
            val r = Rig(this)
            r.port.nextResult = FocusResult.Denied
            r.controller.acquireForPlayback()
            r.port.nextResult = FocusResult.Granted
            at(8_000)
            assertEquals(2, r.port.requests)
            assertEquals(SystemEvent.AudioFocusGained, r.events.last())
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun transientLossThenGainResumesImmediately() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.LossTransient)
            assertEquals(listOf<PlayerEvent>(SystemEvent.AudioFocusLost(transient = true)), r.events)
            assertTrue(r.controller.isWaitingForInterruption)
            r.port.fire(FocusChange.Gain)
            assertEquals(
                listOf<PlayerEvent>(SystemEvent.AudioFocusLost(transient = true), SystemEvent.AudioFocusGained),
                r.events,
            )
            assertFalse(r.controller.isWaitingForInterruption)
            assertEquals(0, r.port.abandons)
        }

    @Test
    fun permanentLossAbandonsThenResumesWhenQuiet() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.Loss)
            assertEquals(1, r.port.abandons)
            assertEquals(listOf<PlayerEvent>(SystemEvent.AudioFocusLost(transient = false)), r.events)
            at(7_999)
            assertEquals(1, r.port.requests)
            at(8_000)
            assertEquals(2, r.port.requests)
            assertEquals(SystemEvent.AudioFocusGained, r.events.last())
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun permanentLossWithAnotherAppBusyWaitsForQuiet() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.probe.quiet = false
            r.port.fire(FocusChange.Loss)
            at(30_000)
            assertEquals(1, r.port.requests)
            r.probe.quiet = true
            r.probe.fire()
            at(30_000 + 2_000)
            assertEquals(2, r.port.requests)
            assertEquals(SystemEvent.AudioFocusGained, r.events.last())
        }

    @Test
    fun resumeRequestDeniedKeepsWaiting() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.Loss)
            r.port.nextResult = FocusResult.Denied
            at(8_000)
            assertEquals(2, r.port.requests)
            assertEquals(1, r.events.size)
            assertTrue(r.controller.isWaitingForInterruption)
        }

    @Test
    fun userActionDuringWaitEndsItWithoutResume() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.Loss)
            r.interrupted = false // pengguna menekan jeda/putar: mesin menghapus gangguan
            at(60_000)
            assertEquals(1, r.port.requests)
            assertEquals(1, r.events.size)
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun duckLowersVolumeWithoutPausingAndGainRestores() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.LossTransientCanDuck)
            r.port.fire(FocusChange.LossTransientCanDuck)
            assertEquals(listOf(AudioFocusController.DUCK_VOLUME), r.volumes)
            assertTrue(r.events.isEmpty())
            assertFalse(r.controller.isWaitingForInterruption)
            r.port.fire(FocusChange.Gain)
            assertEquals(listOf(AudioFocusController.DUCK_VOLUME, AudioFocusController.FULL_VOLUME), r.volumes)
            assertTrue(r.events.isEmpty()) // Gain setelah ducking BUKAN pemulihan gangguan
        }

    @Test
    fun releaseAbandonsRestoresVolumeAndEndsWaiting() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.LossTransientCanDuck)
            r.port.fire(FocusChange.LossTransient)
            r.controller.release()
            assertEquals(1, r.port.abandons)
            assertEquals(AudioFocusController.FULL_VOLUME, r.volumes.last())
            assertFalse(r.controller.isWaitingForInterruption)
            assertFalse(r.probe.watching)
        }

    @Test
    fun autoResumeOffSkipsWaitingButTransientGainStillResumes() =
        runTest {
            val r = Rig(this)
            r.controller.setAutoResumeEnabled(false)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.LossTransient)
            assertFalse(r.controller.isWaitingForInterruption)
            r.port.fire(FocusChange.Gain) // legacy: ExoPlayer tetap melanjutkan sendiri
            assertEquals(SystemEvent.AudioFocusGained, r.events.last())
            // Kehilangan permanen: tidak ada pemulihan otomatis.
            r.port.fire(FocusChange.Loss)
            at(60_000)
            assertEquals(1, r.port.requests)
        }

    @Test
    fun givingUpAfter24HoursReportsToOwner() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.probe.quiet = false
            r.port.fire(FocusChange.Loss)
            at(86_401_000)
            assertEquals(1, r.gaveUps)
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun wakeHoldIsForwardedToOwner() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.port.fire(FocusChange.Loss)
            at(1_000)
            assertEquals(listOf(InterruptionTiming.WAKE_HOLD_MS), r.wakeHolds)
        }
}
