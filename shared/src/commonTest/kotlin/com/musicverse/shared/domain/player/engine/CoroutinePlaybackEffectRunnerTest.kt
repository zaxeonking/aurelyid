package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.PlaybackCoordinator
import com.musicverse.shared.domain.player.PlaybackMachine
import com.musicverse.shared.domain.player.PlaybackPolicy
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.ReverseShuffle
import com.musicverse.shared.domain.player.SavedSession
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.tracks
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CoroutinePlaybackEffectRunnerTest {
    private fun streamFor(track: Track) = ResolvedAudio("https://stream/${track.id.value}", null, null, null, false, null)

    private class ScriptedResolver : AudioSourceResolver {
        val requests = mutableListOf<Pair<Track, Set<AudioSourceId>>>()
        var cancelled = 0
        var script: suspend (Track, Int) -> AudioResolution = { _, _ -> error("script belum diatur") }

        override suspend fun resolve(
            track: Track,
            avoid: Set<AudioSourceId>,
        ): AudioResolution {
            requests += track to avoid
            try {
                return script(track, requests.size)
            } catch (c: CancellationException) {
                cancelled++
                throw c
            }
        }
    }

    private class FakeSessions : PlayerSessionRepository {
        val saves = mutableListOf<Triple<List<Track>, Int, List<Int>?>>()
        val positions = mutableListOf<Pair<String, Double>>()
        val prefsSaved = mutableListOf<PlayerPrefs>()
        var cleared = 0

        private val ok: AppResult<Unit> = Outcome.Ok(Unit)

        override suspend fun save(
            queue: List<Track>,
            index: Int,
            shuffleOrder: List<Int>?,
        ): AppResult<Unit> {
            saves += Triple(queue, index, shuffleOrder)
            return ok
        }

        override suspend fun savePosition(
            trackId: String,
            seconds: Double,
        ): AppResult<Unit> {
            positions += trackId to seconds
            return ok
        }

        override suspend fun load(): SavedSession? = null

        override suspend fun savedPositionAt(): Long = 0L

        override suspend fun clear(): AppResult<Unit> {
            cleared++
            return ok
        }

        // Skenario uji memakai jendela peralihan 5 dtk (bukan bawaan aplikasi, 3 dtk).
        override suspend fun prefs(): PlayerPrefs = PlayerPrefs(crossfadeSeconds = 5)

        override suspend fun setPrefs(prefs: PlayerPrefs): AppResult<Unit> {
            prefsSaved += prefs
            return ok
        }
    }

    private class Rig(
        scope: CoroutineScope,
        nowMs: () -> Long,
    ) {
        val engine = FakePlaybackEngine()
        val resolver = ScriptedResolver()
        val sessions = FakeSessions()
        val recorded = mutableListOf<Track>()
        private val clock =
            object : Clock {
                override fun nowMs(): Long = nowMs()
            }
        val runner = CoroutinePlaybackEffectRunner(scope, engine, resolver, sessions, { recorded += it }, clock)
        val coordinator = PlaybackCoordinator(PlaybackMachine(ReverseShuffle()), clock, runner = runner)

        init {
            runner.bind(coordinator)
        }

        val loads get() = engine.calls.filterIsInstance<EngineCall.Load>()
        val status get() = coordinator.state.status
    }

    private fun TestScope.rig() = Rig(backgroundScope) { testScheduler.currentTime + 1_000_000L }

    private fun Rig.resolveAlways() {
        resolver.script = { t, _ -> AudioResolution.Resolved(streamFor(t)) }
    }

    @Test
    fun playQueueResolvesLoadsAndRecordsOnceEngineConfirms() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()

            assertEquals(1, r.resolver.requests.size)
            val load = r.loads.single()
            assertEquals(streamFor(tracks(3)[0]), load.audio)
            assertEquals(r.coordinator.state.epoch, load.loadId)
            assertTrue(load.autoplay)
            assertEquals(PlaybackStatus.Loading, r.status)
            assertTrue(r.recorded.isEmpty()) // belum dikonfirmasi mesin

            r.engine.emitPlaying()
            runCurrent()
            assertEquals(PlaybackStatus.Playing, r.status)
            assertEquals(listOf(tracks(3)[0]), r.recorded)
            assertTrue(r.sessions.saves.isNotEmpty())
            assertTrue(r.sessions.prefsSaved.isNotEmpty())
        }

    private fun TestScope.playUntilPreloaded(r: Rig) {
        r.engine.supportsCrossfade = true
        r.resolveAlways()
        r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
        runCurrent()
        r.engine.emitPlaying()
        runCurrent()
        r.engine.emitTime(185.0) // sisa 15 dtk: dalam jendela preload (20 dtk)
        runCurrent()
    }

    @Test
    fun preloadResolvesNextTrackAndHandsItToEngine() =
        runTest {
            val r = rig()
            playUntilPreloaded(r)

            assertEquals(listOf("t0", "t1"), r.resolver.requests.map { it.first.id.value })
            val (audio, key) = r.engine.preloads.single()
            assertEquals(streamFor(tracks(3)[1]), audio)
            assertEquals("t1|", key)
            assertTrue(r.engine.armed.isEmpty()) // belum masuk jendela peralihan (crossfade 5 dtk)
        }

    @Test
    fun crossfadeArmsEngineThenSwitchesWithoutResolvingAgain() =
        runTest {
            val r = rig()
            playUntilPreloaded(r)

            r.engine.emitTime(196.0) // sisa 4 dtk <= 5 dtk
            runCurrent()

            assertEquals(listOf(5_000L), r.engine.armed)
            assertEquals(2, r.resolver.requests.size) // jawaban dari persiapan, bukan resolve baru
            assertEquals(2, r.loads.size)
            assertEquals(streamFor(tracks(3)[1]), r.loads[1].audio)
            assertTrue(r.loads[1].cacheKey.orEmpty().startsWith("t1|"))

            r.engine.emitTime(197.0) // lagu lama sudah diganti: tidak memicu lagi
            runCurrent()
            assertEquals(1, r.engine.armed.size)
        }

    @Test
    fun noCrossfadeWhenStopAfterTrackOrEngineHasNoSecondPlayer() =
        runTest {
            val a = rig()
            playUntilPreloaded(a)
            a.coordinator.dispatch(UserAction.SetStopAfterTrack(true))
            a.engine.emitTime(196.0)
            runCurrent()
            assertTrue(a.engine.armed.isEmpty())
            assertEquals(1, a.loads.size)
        }

    @Test
    fun engineWithoutCrossfadeNeverPreloadsOrArms() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()
            r.engine.emitPlaying()
            runCurrent()
            r.engine.emitTime(185.0)
            runCurrent()
            r.engine.emitTime(196.0)
            runCurrent()

            assertTrue(r.engine.preloads.isEmpty())
            assertTrue(r.engine.armed.isEmpty())
            assertEquals(1, r.resolver.requests.size)
        }

    @Test
    fun resolveFailureRetriesAfterBackoff() =
        runTest {
            val r = rig()
            r.resolver.script = { t, n ->
                if (n == 1) AudioResolution.Failed(PlayerErrorCode.Network) else AudioResolution.Resolved(streamFor(t))
            }
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
            runCurrent()
            assertEquals(1, r.resolver.requests.size)

            advanceTimeBy(PlaybackPolicy.RESOLVE_RETRY_STEP_MS - 1)
            runCurrent()
            assertEquals(1, r.resolver.requests.size)

            advanceTimeBy(1)
            runCurrent()
            assertEquals(2, r.resolver.requests.size)
            assertEquals(PlaybackStatus.Loading, r.status)
        }

    @Test
    fun resolverExceptionBecomesFailureAndIsRetried() =
        runTest {
            val r = rig()
            r.resolver.script = { t, n ->
                if (n == 1) throw IllegalStateException("boom") else AudioResolution.Resolved(streamFor(t))
            }
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
            runCurrent()
            assertEquals(PlaybackStatus.Resolving, r.status)

            advanceTimeBy(PlaybackPolicy.RESOLVE_RETRY_STEP_MS)
            runCurrent()
            assertEquals(2, r.resolver.requests.size)
            assertEquals(PlaybackStatus.Loading, r.status)
        }

    @Test
    fun newRequestCancelsPreviousResolve() =
        runTest {
            val r = rig()
            val never = CompletableDeferred<AudioResolution>()
            r.resolver.script = { t, _ ->
                if (t.id.value == "t0") never.await() else AudioResolution.Resolved(streamFor(t))
            }
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 1))
            runCurrent()

            assertEquals(1, r.resolver.cancelled)
            assertEquals(PlaybackStatus.Loading, r.status)
            assertEquals(streamFor(tracks(3)[1]), r.loads.single().audio)
        }

    @Test
    fun loadTimeoutLeadsToFreshResolve() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
            runCurrent()
            assertEquals(1, r.resolver.requests.size)

            // Mesin tidak pernah `Playing`: LoadTimeout 30 dtk, lalu StreamRetry 1,5 dtk, lalu resolve ulang (D12-6).
            advanceTimeBy(PlaybackPolicy.LOAD_TIMEOUT_MS)
            runCurrent()
            assertEquals(1, r.resolver.requests.size)
            advanceTimeBy(PlaybackPolicy.streamRetryDelayMs(1))
            runCurrent()
            assertEquals(2, r.resolver.requests.size)
        }

    @Test
    fun previousReusesCachedAudioWithinWindow() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()
            r.engine.emitPlaying()
            r.coordinator.dispatch(UserAction.Next)
            runCurrent()
            r.engine.emitPlaying()
            runCurrent()
            assertEquals(2, r.resolver.requests.size)

            r.coordinator.dispatch(UserAction.Previous)
            runCurrent()

            assertEquals(2, r.resolver.requests.size) // tidak meminta resolver lagi
            assertEquals(streamFor(tracks(3)[0]), r.loads.last().audio)
            assertEquals(3, r.loads.size)
        }

    @Test
    fun previousAfterWindowResolvesAgain() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()
            r.engine.emitPlaying()
            r.coordinator.dispatch(UserAction.Next)
            runCurrent()
            r.engine.emitPlaying()
            runCurrent()

            advanceTimeBy(CoroutinePlaybackEffectRunner.PREVIOUS_CACHE_MS + 1)
            r.coordinator.dispatch(UserAction.Previous)
            runCurrent()

            assertEquals(3, r.resolver.requests.size)
        }

    @Test
    fun positionIsSavedEveryFiveSecondsWhilePlaying() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.runner.start()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
            runCurrent()
            r.engine.emitPlaying()
            r.engine.emitTime(42.0)
            runCurrent()

            advanceTimeBy(CoroutinePlaybackEffectRunner.POSITION_SAVE_MS)
            runCurrent()
            assertEquals("t0" to 42.0, r.sessions.positions.last())

            r.engine.emitTime(47.0)
            advanceTimeBy(CoroutinePlaybackEffectRunner.POSITION_SAVE_MS)
            runCurrent()
            assertEquals("t0" to 47.0, r.sessions.positions.last())
        }

    @Test
    fun stopStopsEngineAndClearsSession() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(2), 0))
            runCurrent()
            r.engine.emitPlaying()
            r.coordinator.dispatch(UserAction.Stop)
            runCurrent()

            assertEquals(PlaybackStatus.Idle, r.status)
            assertTrue(EngineCall.Stop in r.engine.calls)
            assertEquals(1, r.sessions.cleared)
        }

    @Test
    fun staleEngineReportIsIgnoredAfterNewLoad() =
        runTest {
            val r = rig()
            r.resolveAlways()
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 0))
            runCurrent()
            val oldLoad = r.loads.single().loadId
            r.coordinator.dispatch(UserAction.PlayQueue(tracks(3), 1))
            runCurrent()

            r.engine.emitStale(oldLoad)
            runCurrent()
            assertEquals(PlaybackStatus.Loading, r.status)
        }
}
