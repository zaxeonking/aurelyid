package com.musicverse.shared.domain.player

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Transisi state machine tanpa UI dan tanpa perangkat. Angka waktu dan batas = [PlaybackPolicy]. Ekspektasi berasal
 * dari aturan legacy yang dicatat di `01-current-state.md` §8 dan `05` §7.4, BUKAN dari menjalankan kode legacy:
 * tidak ada tes ini yang sudah dibandingkan dengan `useAudioPlayerController.ts` [I].
 */
class PlaybackMachineTest {
    private fun timer(
        kind: TimerKind,
        h: Harness,
    ) = TimerFired(kind, h.epoch)

    // ---------------------------------------------------------------- memulai

    @Test
    fun playQueueStartsResolvingAndNeverPlaying() {
        val h = Harness().play()
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals("t0", h.s.playback.currentTrack?.id?.value)
        assertEquals(0, h.s.playback.currentIndex)
        val r = h.effectsOf<PlaybackEffect.Resolve>().single()
        assertEquals(h.epoch, r.requestId)
        assertTrue(h.effects.contains(PlaybackEffect.PersistSession))
    }

    @Test
    fun playQueueIgnoresInvalidInput() {
        val h = Harness()
        h.send(UserAction.PlayQueue(emptyList(), 0))
        assertEquals(PlaybackStatus.Idle, h.status)
        h.send(UserAction.PlayQueue(tracks(2), 2))
        h.send(UserAction.PlayQueue(tracks(2), -1))
        h.send(UserAction.PlayQueueItem(0)) // belum ada antrean
        assertEquals(PlaybackStatus.Idle, h.status)
        assertTrue(h.effects.isEmpty())
    }

    @Test
    fun resolvedMovesToLoadingNotPlaying() {
        val h = Harness().play().resolve()
        assertEquals(PlaybackStatus.Loading, h.status)
        val load = h.effectsOf<PlaybackEffect.Load>().single()
        assertEquals(h.epoch, load.loadId)
        assertTrue(load.autoplay)
        assertEquals(0.0, load.startAtSeconds)
        val t = h.effectsOf<PlaybackEffect.StartTimer>().single()
        assertEquals(TimerKind.LoadTimeout, t.kind)
        assertEquals(PlaybackPolicy.LOAD_TIMEOUT_MS, t.delayMs)
    }

    @Test
    fun playingOnlyAfterEngineConfirms() {
        val h = Harness().play()
        for (e in listOf<(Long) -> PlayerEvent>({ ResolverEvent.Resolved(it, audio()) }, { TimerFired(TimerKind.LoadTimeout, it) })) {
            h.send(e(h.epoch))
            assertTrue(h.status != PlaybackStatus.Playing)
        }
        val h2 = Harness().play().resolve()
        assertEquals(PlaybackStatus.Loading, h2.status)
        h2.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Playing, h2.status)
    }

    @Test
    fun recentPlayRecordedOncePerTrack() {
        val h = Harness().play().resolve().engine { EngineEvent.Playing(it) }
        assertEquals(1, h.effectsOf<PlaybackEffect.RecordRecentPlay>().size)
        h.engine { EngineEvent.Waiting(it) }.send(timer(TimerKind.BufferingGrace, h))
        assertEquals(PlaybackStatus.Buffering, h.status)
        h.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Playing, h.status)
        assertTrue(h.effectsOf<PlaybackEffect.RecordRecentPlay>().isEmpty())
    }

    @Test
    fun staleResolverResultIsIgnored() {
        val h = Harness().play()
        val old = h.epoch
        h.send(UserAction.PlayQueueItem(1))
        val before = h.s
        h.send(ResolverEvent.Resolved(old, audio()))
        assertEquals(before, h.s)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals("t1", h.s.playback.currentTrack?.id?.value)
    }

    @Test
    fun staleEngineEventIsIgnored() {
        val h = Harness().play().resolve()
        val oldLoad = h.epoch
        h.send(UserAction.PlayQueueItem(1))
        val before = h.s
        h.send(EngineEvent.Playing(oldLoad))
        h.send(EngineEvent.Ended(oldLoad))
        h.send(EngineEvent.Failed(oldLoad, PlayerErrorCode.Decode))
        assertEquals(before, h.s)
    }

    @Test
    fun staleTimerIsIgnored() {
        val h = Harness().play().resolve()
        val stale = TimerFired(TimerKind.LoadTimeout, h.epoch - 1)
        val before = h.s
        h.send(stale)
        assertEquals(before, h.s)
    }

    @Test
    fun playingEventWhilePausedDoesNotResurrectPlaying() {
        val h = Harness().playing().send(UserAction.Pause)
        assertEquals(PlaybackStatus.Paused, h.status)
        h.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Paused, h.status)
        assertEquals(listOf(PlaybackEffect.EnginePause), h.effects)
    }

    @Test
    fun newSelectionStopsLoadedEngine() {
        val h = Harness().playing()
        h.send(UserAction.PlayQueueItem(2))
        assertTrue(h.effects.contains(PlaybackEffect.EngineStop))
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(2, h.s.playback.currentIndex)
    }

    // ---------------------------------------------------------------- resolve gagal

    @Test
    fun resolveRetriesWithGrowingDelayThenErrors() {
        val h = Harness().play()
        val delays = mutableListOf<Long>()
        repeat(PlaybackPolicy.RESOLVE_MAX_ATTEMPTS - 1) {
            h.send(ResolverEvent.Failed(h.epoch, PlayerErrorCode.ResolveFailed))
            assertEquals(PlaybackStatus.Resolving, h.status)
            delays += h.effectsOf<PlaybackEffect.StartTimer>().single().delayMs
            h.send(timer(TimerKind.ResolveRetry, h))
            assertEquals(1, h.effectsOf<PlaybackEffect.Resolve>().size)
        }
        assertEquals(listOf(2_000L, 4_000L, 6_000L, 8_000L, 8_000L, 8_000L), delays)
        h.send(ResolverEvent.Failed(h.epoch, PlayerErrorCode.ResolveFailed))
        assertEquals(PlaybackStatus.Error, h.status)
        assertEquals(PlayerErrorCode.ResolveFailed, h.errorCode())
        assertFalse(h.s.wantsPlaying)
    }

    @Test
    fun terminalResolveCodesFailImmediately() {
        for (code in listOf(PlayerErrorCode.NoAudio, PlayerErrorCode.ClipOnly)) {
            val h = Harness().play().send(ResolverEvent.Failed(1, code))
            assertEquals(PlaybackStatus.Error, h.status, code.name)
            assertEquals(code, h.errorCode())
        }
    }

    @Test
    fun blockedAndUnsupportedResolveFailuresAreRetriedLikeLegacy() {
        for (code in listOf(PlayerErrorCode.Blocked, PlayerErrorCode.Unsupported)) {
            val h = Harness().play().send(ResolverEvent.Failed(1, code))
            assertEquals(PlaybackStatus.Resolving, h.status, code.name)
            assertEquals(1, h.s.resolveFailures, code.name)
        }
    }

    @Test
    fun offlineResolveWaitsWithoutSpendingAttempts() {
        val h = Harness().play().send(SystemEvent.NetworkChanged(false))
        repeat(10) {
            h.send(ResolverEvent.Failed(h.epoch, PlayerErrorCode.Network))
            assertEquals(PlaybackStatus.Resolving, h.status)
        }
        assertEquals(0, h.s.resolveFailures)
        assertEquals(NetworkWait.Resolve, h.s.networkWait)
        h.send(SystemEvent.NetworkChanged(true))
        assertEquals(1, h.effectsOf<PlaybackEffect.Resolve>().size)
        assertNull(h.s.networkWait)
    }

    @Test
    fun offlineWaitGivesUpAfterTimer() {
        val h = Harness().play().send(SystemEvent.NetworkChanged(false)).send(ResolverEvent.Failed(1, PlayerErrorCode.Network))
        val t = h.effectsOf<PlaybackEffect.StartTimer>().single()
        assertEquals(PlaybackPolicy.WAIT_ONLINE_MAX_MS, t.delayMs)
        h.send(timer(TimerKind.NetworkWait, h))
        assertEquals(PlaybackStatus.Error, h.status)
        assertEquals(PlayerErrorCode.Network, h.errorCode())
    }

    @Test
    fun onlineNetworkFailureRetriesNormally() {
        val h = Harness().play().send(ResolverEvent.Failed(1, PlayerErrorCode.Network))
        assertEquals(1, h.s.resolveFailures)
        assertNull(h.s.networkWait)
    }

    @Test
    fun rejectedSourceIsAvoidedUpToThreeTimes() {
        val h = Harness().play()
        repeat(PlaybackPolicy.MISMATCH_RETRY_MAX) { n ->
            h.send(ResolverEvent.Rejected(h.epoch, AudioSourceId("plugin:s$n"), PlayerErrorCode.ClipOnly))
            assertEquals(PlaybackStatus.Resolving, h.status)
            // Legacy menunggu 1,5 dtk sebelum meminta ulang; Resolve baru keluar saat timer berbunyi.
            val wait = h.effectsOf<PlaybackEffect.StartTimer>().single()
            assertEquals(PlaybackPolicy.MISMATCH_RETRY_DELAY_MS, wait.delayMs)
            assertTrue(h.effectsOf<PlaybackEffect.Resolve>().isEmpty())
            h.send(timer(TimerKind.ResolveRetry, h))
            val r = h.effectsOf<PlaybackEffect.Resolve>().single()
            assertTrue(AudioSourceId("plugin:s$n") in r.avoid)
            assertEquals(n + 1, r.avoid.size)
        }
        h.send(ResolverEvent.Rejected(h.epoch, AudioSourceId("plugin:s9"), PlayerErrorCode.ClipOnly))
        assertEquals(PlaybackStatus.Error, h.status)
        assertEquals(PlayerErrorCode.ClipOnly, h.errorCode())
    }

    // ---------------------------------------------------------------- gagal saat dimuat / diputar

    @Test
    fun loadTimeoutRetriesFromPositionThenNewLinkThenError() {
        val h = Harness().play().resolve()
        var resolves = 0
        var guard = 0
        while (h.status != PlaybackStatus.Error && guard++ < 50) {
            when (h.status) {
                PlaybackStatus.Loading -> {
                    h.send(timer(TimerKind.LoadTimeout, h))
                    if (h.status == PlaybackStatus.Loading || h.status == PlaybackStatus.Buffering) {
                        val st = h.effectsOf<PlaybackEffect.StartTimer>().single()
                        assertEquals(TimerKind.StreamRetry, st.kind)
                        h.send(TimerFired(TimerKind.StreamRetry, h.epoch))
                    }
                }
                PlaybackStatus.Resolving -> {
                    resolves++
                    h.resolve()
                }
                else -> error("status tak terduga ${h.status}")
            }
        }
        assertEquals(PlaybackStatus.Error, h.status)
        assertEquals(PlayerErrorCode.Timeout, h.errorCode())
        // 6 kegagalan per lagu, tiap muat ulang meminta tautan baru; yang ke-7 menyerah.
        assertEquals(6, resolves)
    }

    @Test
    fun streamRetryDelaysGrowByStep() {
        val h = Harness().playing()
        val delays = mutableListOf<Long>()
        repeat(PlaybackPolicy.STREAM_RETRY_PER_LINK) {
            h.engine { EngineEvent.Failed(it, PlayerErrorCode.Decode) }
            delays += h.effectsOf<PlaybackEffect.StartTimer>().single().delayMs
            h.send(TimerFired(TimerKind.StreamRetry, h.epoch))
            h.resolve() // tiap muat ulang meminta tautan baru; jatah per tautan tidak direset
        }
        assertEquals(listOf(1_500L, 3_000L, 4_500L), delays)
    }

    @Test
    fun retryRequestsNewLinkAndResumesFromLastPositionWithNewLoadId() {
        val h = Harness().playing().time(42.0)
        val oldLoad = h.epoch
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Decode) }
        assertEquals(PlaybackStatus.Buffering, h.status)
        h.send(TimerFired(TimerKind.StreamRetry, h.epoch))
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(1, h.effectsOf<PlaybackEffect.Resolve>().size)
        assertEquals(42.0, h.s.startAtSeconds)
        h.resolve()
        val load = h.effectsOf<PlaybackEffect.Load>().single()
        assertEquals(42.0, load.startAtSeconds)
        assertTrue(load.loadId > oldLoad)
        assertEquals(PlaybackStatus.Loading, h.status)
        h.send(EngineEvent.Playing(oldLoad)) // laporan muatan lama tidak dihitung
        assertEquals(PlaybackStatus.Loading, h.status)
        h.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Playing, h.status)
        assertEquals(0, h.s.linkRetries) // berhasil: jatah per tautan direset
    }

    @Test
    fun linkExhaustionReResolvesAvoidingThatSourceAndKeepsPosition() {
        val h = Harness().playing().time(60.0)
        repeat(PlaybackPolicy.STREAM_RETRY_PER_LINK) {
            h.engine { EngineEvent.Failed(it, PlayerErrorCode.Decode) }
            h.send(TimerFired(TimerKind.StreamRetry, h.epoch))
            h.resolve()
        }
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Decode) }
        assertEquals(PlaybackStatus.Resolving, h.status)
        val r = h.effectsOf<PlaybackEffect.Resolve>().single()
        assertTrue(AudioSourceId("plugin:ytmusic") in r.avoid)
        assertEquals(60.0, h.s.startAtSeconds)
        h.resolve()
        assertEquals(60.0, h.effectsOf<PlaybackEffect.Load>().single().startAtSeconds)
    }

    @Test
    fun networkErrorNearEndCountsAsEnded() {
        val h = Harness().playing().time(190.0, 200.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Network) }
        assertEquals(PlaybackStatus.Resolving, h.status) // lanjut ke lagu berikutnya
        assertEquals(1, h.s.playback.currentIndex)
    }

    @Test
    fun timeoutNearEndAlsoCountsAsEndedLikeLegacy() {
        val h = Harness().playing().time(190.0, 200.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Timeout) }
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals(PlaybackStatus.Resolving, h.status)
    }

    @Test
    fun nearEndBoundaryIsInclusiveTwelveSeconds() {
        val h = Harness().playing().time(188.0, 200.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Network) }
        assertEquals(1, h.s.playback.currentIndex)
    }

    @Test
    fun networkErrorNotNearEndRecovers() {
        val h = Harness().playing().time(150.0, 200.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Network) }
        assertEquals(0, h.s.playback.currentIndex)
        assertEquals(PlaybackStatus.Buffering, h.status)
    }

    @Test
    fun decodeErrorNearEndDoesNotCountAsEnded() {
        val h = Harness().playing().time(195.0, 200.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Decode) }
        assertEquals(0, h.s.playback.currentIndex)
    }

    @Test
    fun offlineStreamErrorWaitsThenRequestsNewLinkWhenOnline() {
        val h = Harness().playing().time(80.0).send(SystemEvent.NetworkChanged(false))
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Network) }
        assertEquals(NetworkWait.Reload, h.s.networkWait)
        assertEquals(PlaybackStatus.Buffering, h.status)
        assertEquals(0, h.s.trackRetries)
        h.send(SystemEvent.NetworkChanged(true))
        assertEquals(1, h.effectsOf<PlaybackEffect.Resolve>().size) // tautan baru, bukan URL lama
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(80.0, h.s.startAtSeconds)
        h.resolve()
        val load = h.effectsOf<PlaybackEffect.Load>().single()
        assertEquals(80.0, load.startAtSeconds)
        assertEquals(PlaybackStatus.Loading, h.status)
    }

    @Test
    fun unsupportedStreamErrorFailsImmediately() {
        val h = Harness().playing()
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Unsupported) }
        assertEquals(PlaybackStatus.Error, h.status)
    }

    @Test
    fun retryFromErrorResolvesFromLastPosition() {
        val h = Harness().playing().time(77.0)
        h.engine { EngineEvent.Failed(it, PlayerErrorCode.Unsupported) }
        assertEquals(PlaybackStatus.Error, h.status)
        h.send(UserAction.Retry)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertNull(h.s.playback.error)
        assertEquals(77.0, h.s.startAtSeconds)
        h.resolve()
        assertEquals(77.0, h.effectsOf<PlaybackEffect.Load>().single().startAtSeconds)
    }

    @Test
    fun retryOutsideErrorIsIgnored() {
        val h = Harness().playing()
        val before = h.s
        h.send(UserAction.Retry)
        assertEquals(before, h.s)
    }

    // ---------------------------------------------------------------- buffering

    @Test
    fun waitingBecomesBufferingOnlyAfterGrace() {
        val h = Harness().playing()
        h.engine { EngineEvent.Waiting(it) }
        assertEquals(PlaybackStatus.Playing, h.status)
        val t = h.effectsOf<PlaybackEffect.StartTimer>().single()
        assertEquals(TimerKind.BufferingGrace, t.kind)
        assertEquals(900L, t.delayMs)
        h.send(timer(TimerKind.BufferingGrace, h))
        assertEquals(PlaybackStatus.Buffering, h.status)
    }

    @Test
    fun shortWaitingNeverShowsBuffering() {
        val h = Harness().playing()
        h.engine { EngineEvent.Waiting(it) }.engine { EngineEvent.Playing(it) }
        h.send(timer(TimerKind.BufferingGrace, h))
        assertEquals(PlaybackStatus.Playing, h.status)
    }

    // ---------------------------------------------------------------- jeda / lanjut

    @Test
    fun pauseThenResumeWithinTenMinutesReusesAudio() {
        val h = Harness().playing()
        h.send(UserAction.Pause)
        assertEquals(PlaybackStatus.Paused, h.status)
        assertTrue(h.effects.contains(PlaybackEffect.EnginePause))
        h.advance(PlaybackPolicy.STALE_PAUSE_MS - 1).send(UserAction.Resume)
        assertEquals(PlaybackStatus.Loading, h.status) // belum Playing sampai mesin mengonfirmasi
        assertTrue(h.effects.contains(PlaybackEffect.EnginePlay))
        h.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Playing, h.status)
    }

    @Test
    fun resumeAfterTenMinutesResolvesNewLinkFromPosition() {
        val h = Harness().playing().time(33.0)
        h.send(UserAction.Pause)
        h.advance(PlaybackPolicy.STALE_PAUSE_MS + 1).send(UserAction.Resume)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(33.0, h.s.startAtSeconds)
        assertTrue(h.effects.contains(PlaybackEffect.EngineStop))
    }

    @Test
    fun pauseDuringResolvingCancelsRequest() {
        val h = Harness().play()
        val req = h.epoch
        h.send(UserAction.Pause)
        assertEquals(PlaybackStatus.Paused, h.status)
        h.send(ResolverEvent.Resolved(req, audio()))
        assertEquals(PlaybackStatus.Paused, h.status)
        assertTrue(h.effects.isEmpty())
        h.send(UserAction.Resume)
        assertEquals(PlaybackStatus.Resolving, h.status)
    }

    @Test
    fun externalEnginePauseUpdatesIntent() {
        val h = Harness().playing()
        h.engine { EngineEvent.Paused(it) }
        assertEquals(PlaybackStatus.Paused, h.status)
        assertFalse(h.s.wantsPlaying)
        h.send(UserAction.Resume)
        assertEquals(PlaybackStatus.Loading, h.status)
    }

    @Test
    fun togglePlayPauseCoversAllStatuses() {
        val h = Harness().playing()
        h.send(UserAction.TogglePlayPause)
        assertEquals(PlaybackStatus.Paused, h.status)
        h.send(UserAction.TogglePlayPause)
        assertEquals(PlaybackStatus.Loading, h.status)
        h.send(UserAction.TogglePlayPause)
        assertEquals(PlaybackStatus.Paused, h.status)
        val idle = Harness().send(UserAction.TogglePlayPause)
        assertEquals(PlaybackStatus.Idle, idle.status)
    }

    @Test
    fun pauseInIdleEndedErrorIsNoOp() {
        val idle = Harness()
        idle.send(UserAction.Pause)
        assertEquals(PlaybackStatus.Idle, idle.status)
        val err = Harness().play().send(ResolverEvent.Failed(1, PlayerErrorCode.NoAudio))
        val before = err.s
        err.send(UserAction.Pause)
        assertEquals(before, err.s)
    }

    // ---------------------------------------------------------------- selesai / ulang / berhenti

    @Test
    fun endedAdvancesToNextTrack() {
        val h = Harness().playing()
        h.engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals("t1", h.effectsOf<PlaybackEffect.Resolve>().single().track.id.value)
    }

    @Test
    fun doubleEndedWithinWindowIsIgnored() {
        val h = Harness().playing()
        h.engine { EngineEvent.Ended(it) }
        // `ended` kedua untuk muatan yang sama dalam 2,5 dtk: muatan sudah berganti, jadi tidak boleh melompat dua lagu.
        val loadOfFirst = h.epoch
        h.resolve().engine { EngineEvent.Playing(it) }
        h.send(EngineEvent.Ended(h.epoch), h.now + 100)
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals(PlaybackStatus.Playing, h.status)
        assertTrue(loadOfFirst > 0)
        // setelah jendela lewat, ended sah
        h.send(EngineEvent.Ended(h.epoch), h.now + PlaybackPolicy.DOUBLE_ENDED_WINDOW_MS + 1)
        assertEquals(2, h.s.playback.currentIndex)
    }

    @Test
    fun endedAtLastTrackEndsQueueAndResumeRestartsIt() {
        val h = Harness().playing(index = 2)
        h.engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Ended, h.status)
        assertFalse(h.s.wantsPlaying)
        h.send(UserAction.Resume)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(2, h.s.playback.currentIndex)
        assertEquals(0.0, h.s.startAtSeconds)
    }

    @Test
    fun restartQueueOptionRestartsFromFirst() {
        val h = Harness(restartQueue = true).playing(index = 2)
        h.engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(0, h.s.playback.currentIndex)
    }

    @Test
    fun singleTrackQueueNeverRestartsEvenWithOption() {
        val h = Harness(restartQueue = true).playing(queue = tracks(1))
        h.engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Ended, h.status)
    }

    @Test
    fun repeatOneReplaysSameTrackForever() {
        val h = Harness().playing().send(UserAction.CycleRepeat).send(UserAction.CycleRepeat)
        assertEquals(RepeatMode.One, h.s.repeat)
        repeat(3) { n ->
            h.send(EngineEvent.Ended(h.epoch), h.now + 10_000)
            assertEquals(0, h.s.playback.currentIndex, "putaran $n")
            h.resolve().engine { EngineEvent.Playing(it) }
        }
    }

    @Test
    fun repeatOnceReplaysOnceThenContinues() {
        val h = Harness().playing().send(UserAction.CycleRepeat)
        assertEquals(RepeatMode.Once, h.s.repeat)
        h.send(EngineEvent.Ended(h.epoch), h.now + 10_000)
        assertEquals(0, h.s.playback.currentIndex)
        assertTrue(h.s.repeatingOnce)
        assertTrue(h.s.queueState().repeatingOnce)
        h.resolve().engine { EngineEvent.Playing(it) }
        h.send(EngineEvent.Ended(h.epoch), h.now + 10_000)
        assertEquals(1, h.s.playback.currentIndex)
        assertFalse(h.s.repeatingOnce)
    }

    @Test
    fun userNextClearsRepeatOnceFlagAndIgnoresRepeatOne() {
        val h = Harness().playing().send(UserAction.CycleRepeat).send(UserAction.CycleRepeat)
        h.send(UserAction.Next)
        assertEquals(1, h.s.playback.currentIndex)
    }

    @Test
    fun stopAfterTrackFiresOnce() {
        val h = Harness().playing().send(UserAction.SetStopAfterTrack(true))
        h.engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Ended, h.status)
        assertFalse(h.s.stopAfterTrack)
        h.send(UserAction.Resume).resolve().engine { EngineEvent.Playing(it) }
        h.send(EngineEvent.Ended(h.epoch), h.now + 10_000)
        assertEquals(PlaybackStatus.Resolving, h.status) // tidak berhenti lagi
        assertEquals(1, h.s.playback.currentIndex)
    }

    @Test
    fun stopAfterTrackBeatsRepeatOne() {
        val h = Harness().playing().send(UserAction.CycleRepeat).send(UserAction.CycleRepeat)
        h.send(UserAction.SetStopAfterTrack(true)).engine { EngineEvent.Ended(it) }
        assertEquals(PlaybackStatus.Ended, h.status)
    }

    // ---------------------------------------------------------------- next / previous / seek

    @Test
    fun nextAtEndOfQueueIsNoOp() {
        val h = Harness().playing(index = 2)
        val before = h.s
        h.send(UserAction.Next)
        assertEquals(before, h.s)
    }

    @Test
    fun previousAfterThreeSecondsRestartsTrack() {
        val h = Harness().playing(index = 1).time(10.0)
        h.send(UserAction.Previous)
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals(listOf(PlaybackEffect.EngineSeek(0.0)), h.effects)
        assertEquals(PlaybackStatus.Playing, h.status)
    }

    @Test
    fun previousAtThreeSecondsOrLessGoesToPreviousTrack() {
        val h = Harness().playing(index = 1).time(3.0)
        h.send(UserAction.Previous)
        assertEquals(0, h.s.playback.currentIndex)
        assertEquals(PlaybackStatus.Resolving, h.status)
    }

    @Test
    fun previousAfterThreeSecondsButNotSeekableGoesToPreviousTrack() {
        val h = Harness().playing(index = 1).time(30.0, seekable = false)
        h.send(UserAction.Previous)
        assertEquals(0, h.s.playback.currentIndex)
    }

    @Test
    fun previousOnFirstTrackRestartsIt() {
        val h = Harness().playing(index = 0).time(1.0)
        h.send(UserAction.Previous)
        assertEquals(0, h.s.playback.currentIndex)
        assertEquals(listOf(PlaybackEffect.EngineSeek(0.0)), h.effects)
    }

    @Test
    fun seekWithinTrackSeeksEngine() {
        val h = Harness().playing().time(5.0)
        h.send(UserAction.Seek(120.0))
        assertEquals(listOf(PlaybackEffect.EngineSeek(120.0)), h.effects)
        assertEquals(120.0, h.s.positionSeconds)
        h.send(UserAction.Seek(-5.0))
        assertEquals(listOf(PlaybackEffect.EngineSeek(0.0)), h.effects)
    }

    @Test
    fun seekToEndGoesToNextTrack() {
        val h = Harness().playing().time(5.0, 200.0)
        h.send(UserAction.Seek(200.0))
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals(PlaybackStatus.Resolving, h.status)
        h.send(UserAction.Seek(Double.NaN))
        assertEquals(1, h.s.playback.currentIndex)
    }

    @Test
    fun seekIgnoredWhenNotSeekableOrNotLoaded() {
        val h = Harness().playing().time(5.0, seekable = false)
        h.send(UserAction.Seek(50.0))
        assertTrue(h.effects.isEmpty())
        val idle = Harness().send(UserAction.Seek(5.0))
        assertTrue(idle.effects.isEmpty())
        val resolving = Harness().play().send(UserAction.Seek(5.0))
        assertTrue(resolving.effects.isEmpty())
    }

    @Test
    fun seekOnRestoredSessionRemembersPositionForResume() {
        val h = Harness().send(UserAction.RestoreSession(SavedSession(tracks(3), 1, null, 10.0), PlayerPrefs()))
        h.send(UserAction.Seek(90.0))
        assertEquals(90.0, h.s.startAtSeconds)
        assertTrue(h.effects.isEmpty())
        h.send(UserAction.Seek(9_999.0)) // dibatasi durasi lagu (200)
        assertEquals(200.0, h.s.startAtSeconds)
    }

    // ---------------------------------------------------------------- acak / mode

    @Test
    fun shuffleToggleBuildsOrderStartingAtCurrentAndNextFollowsIt() {
        val h = Harness().playing(queue = tracks(4), index = 1)
        h.send(UserAction.ToggleShuffle)
        assertTrue(h.s.shuffleEnabled)
        assertEquals(listOf(1, 3, 2, 0), h.s.playback.shuffleOrder)
        h.send(UserAction.Next)
        assertEquals(3, h.s.playback.currentIndex)
        h.send(UserAction.ToggleShuffle)
        assertNull(h.s.playback.shuffleOrder)
        assertFalse(h.s.shuffleEnabled)
    }

    @Test
    fun playQueueWithShuffleEnabledStartsOrderAtChosenIndex() {
        val h = Harness().send(UserAction.ToggleShuffle) // tanpa antrean: hanya penanda
        assertTrue(h.s.shuffleEnabled)
        assertNull(h.s.playback.shuffleOrder)
        h.send(UserAction.PlayQueue(tracks(4), 2))
        assertEquals(2, h.s.playback.shuffleOrder?.first())
        assertTrue(h.s.playback.hasConsistentQueue())
    }

    @Test
    fun hasPreviousAndHasNextFollowShuffleOrder() {
        val h = Harness().playing(queue = tracks(3), index = 2).send(UserAction.ToggleShuffle)
        // order = 2,1,0 -> dari 2 ada berikutnya (1), tidak ada sebelumnya
        assertTrue(h.s.queueState().hasNext)
        assertFalse(h.s.queueState().hasPrevious)
    }

    @Test
    fun crossfadeIsSanitized() {
        val h = Harness().send(UserAction.SetCrossfade(8))
        assertEquals(8, h.s.crossfadeSeconds)
        h.send(UserAction.SetCrossfade(7))
        assertEquals(0, h.s.crossfadeSeconds)
        assertEquals(0, h.s.queueState().crossfadeSeconds)
        assertEquals(PlayerPrefs(false, RepeatMode.Off, 0), h.s.toPrefs())
    }

    // ---------------------------------------------------------------- antrean lewat mesin

    @Test
    fun addToQueueWhenIdleStartsPlayback() {
        val h = Harness().send(UserAction.AddToQueue(track(5), QueuePosition.Next, fromSearch = true))
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals("t5", h.s.playback.currentTrack?.id?.value)
    }

    @Test
    fun duplicateIdsPlayAsSeparateEntries() {
        val h = Harness().playing(queue = listOf(track(0), track(1), track(0)), index = 0)
        h.advance(10_000).engine { EngineEvent.Ended(it) }
        assertEquals(1, h.s.playback.currentIndex)
        h.resolve()
        h.engine { EngineEvent.Playing(it) }
        h.advance(10_000).engine { EngineEvent.Ended(it) }
        assertEquals(2, h.s.playback.currentIndex)
        assertEquals("t0", h.s.playback.currentTrack?.id?.value)
    }

    @Test
    fun addToQueueNeverRejects() {
        val h = Harness().playing()
        val size = h.s.playback.queue.size
        h.send(UserAction.AddToQueue(track(9), QueuePosition.Next, fromSearch = false))
        h.send(UserAction.AddToQueue(track(0), QueuePosition.Next, fromSearch = true))
        h.send(UserAction.AddToQueue(track(2), QueuePosition.End, fromSearch = false))
        assertEquals(size + 3, h.s.playback.queue.size)
    }

    @Test
    fun queueEditsKeepCurrentTrackPlayingAndPersist() {
        val h = Harness().playing(queue = tracks(4), index = 1)
        h.send(UserAction.AddToQueue(track(9), QueuePosition.Next, fromSearch = true))
        assertEquals(PlaybackStatus.Playing, h.status)
        assertEquals(listOf("t0", "t1", "t9", "t2", "t3"), h.s.playback.queue.map { it.id.value })
        assertEquals(listOf(PlaybackEffect.PersistSession), h.effects)
        h.send(UserAction.MoveUpcoming(0, 2))
        assertEquals(listOf("t0", "t1", "t2", "t3", "t9"), h.s.playback.queue.map { it.id.value })
        h.send(UserAction.RemoveUpcoming(0))
        assertEquals(listOf("t0", "t1", "t3", "t9"), h.s.playback.queue.map { it.id.value })
        assertEquals("t1", h.s.playback.currentTrack?.id?.value)
        assertTrue(h.s.playback.hasConsistentQueue())
        h.send(UserAction.MoveUpcoming(7, 0))
        assertTrue(h.effects.isEmpty())
    }

    // ---------------------------------------------------------------- preload

    @Test
    fun preloadRequestedOnceNearEndOnlyWhenThereIsANext() {
        val h = Harness().playing()
        h.time(100.0)
        assertTrue(h.effectsOf<PlaybackEffect.Preload>().isEmpty())
        h.time(181.0)
        assertEquals("t1", h.effectsOf<PlaybackEffect.Preload>().single().track.id.value)
        h.time(185.0)
        assertTrue(h.effectsOf<PlaybackEffect.Preload>().isEmpty())
        val last = Harness().playing(index = 2).time(190.0)
        assertTrue(last.effectsOf<PlaybackEffect.Preload>().isEmpty())
    }

    // ---------------------------------------------------------------- gangguan, fokus audio, output

    @Test
    fun transientFocusLossPausesAndFocusGainResumes() {
        val h = Harness().playing().time(20.0)
        h.send(SystemEvent.AudioFocusLost(transient = true))
        assertEquals(PlaybackStatus.Paused, h.status)
        assertTrue(h.effects.contains(PlaybackEffect.EnginePause))
        assertEquals(true, h.s.interruption?.resumeWanted)
        h.advance(60_000).send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Loading, h.status) // masih menunggu konfirmasi mesin
        assertTrue(h.effects.contains(PlaybackEffect.EnginePlay))
        assertNull(h.s.interruption)
        h.engine { EngineEvent.Playing(it) }
        assertEquals(PlaybackStatus.Playing, h.status)
    }

    @Test
    fun permanentFocusLossAlsoResumesAfterFocusGainLikeLegacy() {
        val h = Harness().playing()
        h.send(SystemEvent.AudioFocusLost(transient = false))
        assertEquals(PlaybackStatus.Paused, h.status)
        h.send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Loading, h.status) // menunggu konfirmasi mesin, bukan langsung Playing
        assertTrue(h.effects.contains(PlaybackEffect.EnginePlay))
        assertNull(h.s.interruption)
    }

    @Test
    fun focusGainDoesNothingIfUserPausedMeanwhile() {
        val h = Harness().playing()
        h.send(SystemEvent.AudioFocusLost(true))
        h.send(UserAction.Resume).send(UserAction.Pause) // pengguna memutuskan sendiri
        h.send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Paused, h.status)
    }

    @Test
    fun focusGainAfterGiveUpWindowDoesNotResume() {
        val h = Harness().playing()
        h.send(SystemEvent.AudioFocusLost(true))
        h.advance(PlaybackPolicy.INTERRUPTION_GIVE_UP_MS + 1).send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Paused, h.status)
        assertNull(h.s.interruption)
    }

    @Test
    fun focusGainAfterLongInterruptionWithinGiveUpResolvesFreshLink() {
        val h = Harness().playing().time(50.0)
        h.send(SystemEvent.AudioFocusLost(true))
        h.advance(PlaybackPolicy.STALE_PAUSE_MS + 1).send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(50.0, h.s.startAtSeconds)
    }

    @Test
    fun focusLossWhileAlreadyPausedIsIgnored() {
        val h = Harness().playing().send(UserAction.Pause)
        h.send(SystemEvent.AudioFocusLost(true))
        assertNull(h.s.interruption)
        h.send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Paused, h.status) // jeda pengguna tidak dibatalkan sistem
    }

    @Test
    fun focusLossDuringResolvingCancelsAndResumesLater() {
        val h = Harness().play()
        val req = h.epoch
        h.send(SystemEvent.AudioFocusLost(true))
        assertEquals(PlaybackStatus.Paused, h.status)
        h.send(ResolverEvent.Resolved(req, audio()))
        assertEquals(PlaybackStatus.Paused, h.status) // tidak menyala di tengah panggilan
        h.send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Resolving, h.status)
    }

    @Test
    fun focusLossInIdleEndedErrorIsIgnored() {
        val idle = Harness().send(SystemEvent.AudioFocusLost(true))
        assertEquals(PlaybackStatus.Idle, idle.status)
        val ended = Harness().playing(index = 2)
        ended.engine { EngineEvent.Ended(it) }
        ended.send(SystemEvent.AudioFocusLost(true))
        assertEquals(PlaybackStatus.Ended, ended.status)
    }

    @Test
    fun becameNoisyPausesWithoutAutoResume() {
        val h = Harness().playing()
        h.send(SystemEvent.BecameNoisy)
        assertEquals(PlaybackStatus.Paused, h.status)
        assertTrue(h.effects.contains(PlaybackEffect.EnginePause))
        assertNull(h.s.interruption)
        h.send(SystemEvent.AudioFocusGained)
        assertEquals(PlaybackStatus.Paused, h.status)
    }

    @Test
    fun becameNoisyWhenNotPlayingIsIgnored() {
        val h = Harness().playing().send(UserAction.Pause)
        val before = h.s
        h.send(SystemEvent.BecameNoisy)
        assertEquals(before, h.s)
    }

    @Test
    fun noisyWhileBufferingAndLoadingPauses() {
        val h = Harness().play().resolve()
        h.send(SystemEvent.BecameNoisy)
        assertEquals(PlaybackStatus.Paused, h.status)
        val b = Harness().playing()
        b.engine { EngineEvent.Waiting(it) }.send(TimerFired(TimerKind.BufferingGrace, b.epoch))
        assertEquals(PlaybackStatus.Buffering, b.status)
        b.send(SystemEvent.BecameNoisy)
        assertEquals(PlaybackStatus.Paused, b.status)
    }

    // ---------------------------------------------------------------- siklus hidup app

    @Test
    fun backgroundingDoesNotPausePlaybackButPersists() {
        val h = Harness().playing()
        h.send(SystemEvent.AppBackgrounded)
        assertEquals(PlaybackStatus.Playing, h.status)
        assertFalse(h.s.foreground)
        assertEquals(listOf(PlaybackEffect.PersistSession), h.effects)
        h.send(SystemEvent.AppForegrounded)
        assertEquals(PlaybackStatus.Playing, h.status)
        assertTrue(h.s.foreground)
    }

    @Test
    fun restoreSessionStartsPausedWithoutAudio() {
        val h = Harness()
        h.send(
            UserAction.RestoreSession(
                SavedSession(tracks(3), 1, listOf(1, 0, 2), 42.5),
                PlayerPrefs(shuffle = true, repeat = RepeatMode.Once, crossfadeSeconds = 3),
            ),
        )
        assertEquals(PlaybackStatus.Paused, h.status)
        assertEquals("t1", h.s.playback.currentTrack?.id?.value)
        assertNull(h.s.playback.resolvedAudio)
        assertFalse(h.s.engineLoaded)
        assertTrue(h.effects.isEmpty())
        assertEquals(RepeatMode.Once, h.s.repeat)
        assertEquals(3, h.s.crossfadeSeconds)
        h.send(UserAction.Resume)
        assertEquals(PlaybackStatus.Resolving, h.status)
        assertEquals(42.5, h.s.startAtSeconds)
        h.resolve()
        assertEquals(42.5, h.effectsOf<PlaybackEffect.Load>().single().startAtSeconds)
    }

    @Test
    fun resumeFromPositionWithinThreeSecondsOfEndStartsFromBeginning() {
        val h = Harness()
        h.send(UserAction.RestoreSession(SavedSession(tracks(3), 1, null, 198.0), PlayerPrefs()))
        h.send(UserAction.Resume)
        h.resolve()
        assertEquals(0.0, h.effectsOf<PlaybackEffect.Load>().single().startAtSeconds)
    }

    @Test
    fun resumeFromPositionJustOutsideEndMarginKeepsPosition() {
        val h = Harness()
        h.send(UserAction.RestoreSession(SavedSession(tracks(3), 1, null, 196.0), PlayerPrefs()))
        h.send(UserAction.Resume)
        h.resolve()
        assertEquals(196.0, h.effectsOf<PlaybackEffect.Load>().single().startAtSeconds)
    }

    @Test
    fun restoreSessionIgnoredUnlessIdleOrInvalid() {
        val h = Harness().playing()
        val before = h.s
        h.send(UserAction.RestoreSession(SavedSession(tracks(2), 0, null, 0.0), PlayerPrefs()))
        assertEquals(before, h.s)
        val idle = Harness().send(UserAction.RestoreSession(SavedSession(tracks(2), 5, null, 0.0), PlayerPrefs()))
        assertEquals(PlaybackStatus.Idle, idle.status)
    }

    @Test
    fun stopResetsToIdleClearsSessionAndKeepsPrefs() {
        val h = Harness().playing().send(UserAction.CycleRepeat).send(UserAction.ToggleShuffle)
        val resolveAfter = h.epoch
        h.send(UserAction.Stop)
        assertEquals(PlaybackStatus.Idle, h.status)
        assertNull(h.s.playback.currentTrack)
        assertTrue(h.s.playback.queue.isEmpty())
        assertNull(h.s.playback.currentIndex)
        assertTrue(h.effects.contains(PlaybackEffect.ClearSession))
        assertTrue(h.effects.contains(PlaybackEffect.EngineStop))
        assertEquals(RepeatMode.Once, h.s.repeat)
        assertTrue(h.s.shuffleEnabled)
        val before = h.s
        h.send(EngineEvent.Playing(resolveAfter))
        h.send(ResolverEvent.Resolved(resolveAfter, audio()))
        assertEquals(before, h.s)
    }

    @Test
    fun everyTimerCancelledOnNewSelection() {
        val h = Harness().playing()
        h.send(UserAction.PlayQueueItem(1))
        val cancelled = h.effectsOf<PlaybackEffect.CancelTimer>().map { it.kind }.toSet()
        assertEquals(TimerKind.entries.toSet(), cancelled)
        assertNotNull(h.effectsOf<PlaybackEffect.Resolve>().singleOrNull())
    }
}
