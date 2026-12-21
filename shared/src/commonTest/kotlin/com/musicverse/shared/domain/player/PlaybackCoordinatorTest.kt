package com.musicverse.shared.domain.player

import com.musicverse.shared.core.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaybackCoordinatorTest {
    private class FakeClock(
        var t: Long = 1_000L,
    ) : Clock {
        override fun nowMs() = t
    }

    @Test
    fun snapshotFlowFollowsState() {
        val c = PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), FakeClock()) { _, _ -> }
        assertEquals(PlaybackStatus.Idle, c.snapshot.value.state.status)
        c.dispatch(UserAction.PlayQueue(tracks(3), 0))
        assertEquals(PlaybackStatus.Resolving, c.snapshot.value.state.status)
        assertTrue(c.snapshot.value.queueState.hasNext)
        assertEquals(c.state.playback, c.snapshot.value.state)
    }

    @Test
    fun nestedDispatchIsQueuedAndRunnerSeesCommittedState() {
        val log = mutableListOf<String>()
        lateinit var coordinator: PlaybackCoordinator
        coordinator =
            PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), FakeClock()) { effect, state ->
                when (effect) {
                    is PlaybackEffect.Resolve -> {
                        log += "resolve:${state.status}"
                        // runner menjawab sinkron di tengah transisi: harus diantrekan, bukan disela
                        coordinator.dispatch(ResolverEvent.Resolved(effect.requestId, audio()))
                        log += "after-dispatch:${coordinator.state.status}"
                    }
                    is PlaybackEffect.Load -> {
                        log += "load:${state.status}"
                        coordinator.dispatch(EngineEvent.Playing(effect.loadId))
                    }
                    else -> Unit
                }
            }
        coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
        assertEquals(PlaybackStatus.Playing, coordinator.state.status)
        // runner dipanggil dengan state SETELAH transisi, dan event bersarang tidak menyela runner yang sedang jalan
        assertEquals(listOf("resolve:Resolving", "after-dispatch:Resolving", "load:Loading"), log)
    }

    @Test
    fun usesInjectedClockForTimeRules() {
        val clock = FakeClock()
        val c = PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), clock) { _, _ -> }
        c.dispatch(UserAction.PlayQueue(tracks(2), 0))
        c.dispatch(ResolverEvent.Resolved(c.state.epoch, audio()))
        c.dispatch(EngineEvent.Playing(c.state.epoch))
        c.dispatch(UserAction.Pause)
        clock.t += PlaybackPolicy.STALE_PAUSE_MS + 1
        c.dispatch(UserAction.Resume)
        assertEquals(PlaybackStatus.Resolving, c.state.status)
    }

    @Test
    fun eventsProcessedInArrivalOrder() {
        val seen = mutableListOf<PlaybackStatus>()
        lateinit var c: PlaybackCoordinator
        c =
            PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), FakeClock()) { effect, _ ->
                if (effect is PlaybackEffect.EngineStop) {
                    c.dispatch(UserAction.Pause)
                    c.dispatch(UserAction.Resume)
                }
            }
        c.dispatch(UserAction.PlayQueue(tracks(3), 0))
        c.dispatch(ResolverEvent.Resolved(c.state.epoch, audio()))
        c.dispatch(EngineEvent.Playing(c.state.epoch))
        c.dispatch(UserAction.Stop)
        // Stop -> Idle; Pause/Resume yang diantrekan oleh runner jatuh pada Idle dan tidak berpengaruh
        seen += c.state.status
        assertEquals(listOf(PlaybackStatus.Idle), seen)
    }
}
