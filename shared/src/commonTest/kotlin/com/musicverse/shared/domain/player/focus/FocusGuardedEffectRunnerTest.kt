package com.musicverse.shared.domain.player.focus

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackCoordinator
import com.musicverse.shared.domain.player.PlaybackEffect
import com.musicverse.shared.domain.player.PlaybackEffectRunner
import com.musicverse.shared.domain.player.PlaybackMachine
import com.musicverse.shared.domain.player.PlaybackState
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.ResolverEvent
import com.musicverse.shared.domain.player.ReverseShuffle
import com.musicverse.shared.domain.player.SystemEvent
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.tracks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import com.musicverse.shared.domain.player.audio as sampleAudio

@OptIn(ExperimentalCoroutinesApi::class)
class FocusGuardedEffectRunnerTest {
    /** Rakitan dengan coordinator + mesin Fase 11 ASLI; hanya mesin audio dan fokus yang palsu. */
    private class Rig(
        scope: TestScope,
    ) {
        val port = FakeFocusPort()
        val probe = FakeActivityProbe()
        val forwarded = mutableListOf<PlaybackEffect>()
        val volumes = mutableListOf<Float>()
        lateinit var coordinator: PlaybackCoordinator

        val controller =
            AudioFocusController(
                scope = scope.backgroundScope,
                port = port,
                probe = probe,
                dispatch = { event: PlayerEvent -> coordinator.dispatch(event) },
                isInterrupted = { coordinator.state.interruption != null },
                setEngineVolume = { volumes += it },
                elapsedMs = { scope.testScheduler.currentTime },
            )
        val runner = FocusGuardedEffectRunner(PlaybackEffectRunner { effect, _ -> forwarded += effect }, controller)

        init {
            val clock =
                object : Clock {
                    override fun nowMs(): Long = scope.testScheduler.currentTime + 1_000_000L
                }
            coordinator = PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), clock, runner = runner)
        }

        val status get() = coordinator.state.status
        val loads get() = forwarded.filterIsInstance<PlaybackEffect.Load>()

        fun startAndResolve() {
            coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            coordinator.dispatch(ResolverEvent.Resolved(coordinator.state.epoch, sampleAudio()))
        }
    }

    private fun stateWith(status: PlaybackStatus) = MachineState(playback = PlaybackState(status = status))

    // ------------------------------------------------------------ unit: pembungkus

    @Test
    fun loadWithAutoplayAcquiresFocusFirstAndForwardsUnchanged() =
        runTest {
            val r = Rig(this)
            r.startAndResolve()
            assertEquals(1, r.port.requests)
            assertEquals(listOf(true), r.loads.map { it.autoplay })
        }

    @Test
    fun loadWithoutAutoplayDoesNotTouchFocus() =
        runTest {
            val r = Rig(this)
            val load = PlaybackEffect.Load(5, sampleAudio(), 12.0, autoplay = false)
            r.runner.run(load, stateWith(PlaybackStatus.Paused))
            assertEquals(0, r.port.requests)
            assertEquals(listOf<PlaybackEffect>(load), r.forwarded)
        }

    @Test
    fun enginePlayDeniedIsNotForwardedAndReportsTransientLoss() =
        runTest {
            val r = Rig(this)
            r.port.nextResult = FocusResult.Denied
            r.runner.run(PlaybackEffect.EnginePlay, stateWith(PlaybackStatus.Loading))
            assertTrue(r.forwarded.none { it == PlaybackEffect.EnginePlay })
            assertTrue(r.controller.isWaitingForInterruption)
        }

    @Test
    fun engineStopReleasesFocusOnlyWhenIdleOrError() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.runner.run(PlaybackEffect.EngineStop, stateWith(PlaybackStatus.Resolving)) // pindah lagu
            assertEquals(0, r.port.abandons)
            r.runner.run(PlaybackEffect.EngineStop, stateWith(PlaybackStatus.Idle)) // berhenti total
            assertEquals(1, r.port.abandons)
            r.controller.acquireForPlayback()
            r.runner.run(PlaybackEffect.EngineStop, stateWith(PlaybackStatus.Error))
            assertEquals(2, r.port.abandons)
            assertEquals(3, r.forwarded.count { it == PlaybackEffect.EngineStop })
        }

    @Test
    fun enginePauseKeepsFocusSoTransientGainStillArrives() =
        runTest {
            val r = Rig(this)
            r.controller.acquireForPlayback()
            r.runner.run(PlaybackEffect.EnginePause, stateWith(PlaybackStatus.Paused))
            assertEquals(0, r.port.abandons)
            assertEquals(listOf<PlaybackEffect>(PlaybackEffect.EnginePause), r.forwarded)
        }

    // ------------------------------------------------------------ integrasi dengan mesin Fase 11

    @Test
    fun incomingCallPausesThenResumesWhenCallEnds() =
        runTest {
            val r = Rig(this)
            r.startAndResolve()
            val load = assertNotNull(r.loads.lastOrNull())
            r.coordinator.dispatch(EngineEvent.Playing(load.loadId))
            assertEquals(PlaybackStatus.Playing, r.status)

            r.port.fire(FocusChange.LossTransient) // panggilan masuk
            assertEquals(PlaybackStatus.Paused, r.status)
            assertNotNull(r.coordinator.state.interruption)
            assertTrue(r.forwarded.contains(PlaybackEffect.EnginePause))

            r.port.fire(FocusChange.Gain) // panggilan selesai
            assertEquals(PlaybackStatus.Loading, r.status)
            assertEquals(null, r.coordinator.state.interruption)
            assertTrue(r.forwarded.contains(PlaybackEffect.EnginePlay))
            assertEquals(1, r.port.requests) // fokus masih dipegang, tidak diminta ulang
        }

    @Test
    fun otherAppTakesFocusThenStopsPlaybackResumesAfterQuiet() =
        runTest {
            val r = Rig(this)
            r.startAndResolve()
            val load = assertNotNull(r.loads.lastOrNull())
            r.coordinator.dispatch(EngineEvent.Playing(load.loadId))

            r.port.fire(FocusChange.Loss)
            assertEquals(PlaybackStatus.Paused, r.status)
            assertEquals(1, r.port.abandons)

            at(8_000) // tak pernah terlihat sibuk: lanjut setelah 8 dtk
            assertEquals(2, r.port.requests)
            assertEquals(PlaybackStatus.Loading, r.status)
            assertTrue(r.forwarded.contains(PlaybackEffect.EnginePlay))
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun userPausingDuringWaitIsNeverOverriddenByAutoResume() =
        runTest {
            val r = Rig(this)
            r.startAndResolve()
            val load = assertNotNull(r.loads.lastOrNull())
            r.coordinator.dispatch(EngineEvent.Playing(load.loadId))
            r.port.fire(FocusChange.Loss)

            r.coordinator.dispatch(UserAction.Resume) // pengguna menekan putar, lalu jeda
            r.coordinator.dispatch(UserAction.Pause)
            at(60_000)
            assertEquals(PlaybackStatus.Paused, r.status)
            assertEquals(null, r.coordinator.state.interruption)
            assertFalse(r.controller.isWaitingForInterruption)
        }

    @Test
    fun startingPlaybackDuringACallWaitsInsteadOfPlayingOverIt() =
        runTest {
            val r = Rig(this)
            r.port.nextResult = FocusResult.Denied
            r.startAndResolve()
            // Audio dimuat tetapi diam; mesin menjeda dan menunggu.
            assertEquals(listOf(false), r.loads.map { it.autoplay })
            assertEquals(PlaybackStatus.Paused, r.status)
            assertNotNull(r.coordinator.state.interruption)
            assertTrue(r.controller.isWaitingForInterruption)

            r.port.nextResult = FocusResult.Granted
            at(8_000)
            assertEquals(PlaybackStatus.Loading, r.status)
            assertTrue(r.forwarded.contains(PlaybackEffect.EnginePlay))
        }

    @Test
    fun becameNoisyPausesAndNeverAutoResumes() =
        runTest {
            val r = Rig(this)
            r.startAndResolve()
            val load = assertNotNull(r.loads.lastOrNull())
            r.coordinator.dispatch(EngineEvent.Playing(load.loadId))

            r.coordinator.dispatch(SystemEvent.BecameNoisy)
            assertEquals(PlaybackStatus.Paused, r.status)
            assertFalse(r.controller.isWaitingForInterruption)
            at(60_000)
            assertEquals(PlaybackStatus.Paused, r.status)
        }
}
