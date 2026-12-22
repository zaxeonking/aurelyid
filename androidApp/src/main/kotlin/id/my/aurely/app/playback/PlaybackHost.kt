package id.my.aurely.app.playback

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.network.AndroidNetworkWatcher
import id.my.aurely.shared.core.network.DistinctOnline
import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.data.stored.ENGINE_SETTINGS_KEY
import id.my.aurely.shared.data.stored.RADIO_SETTINGS_KEY
import id.my.aurely.shared.data.stored.SMART_SHUFFLE_KEY
import id.my.aurely.shared.data.stored.readAutoResume
import id.my.aurely.shared.data.stored.readRadioAuto
import id.my.aurely.shared.data.stored.readSmartShuffle
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.player.MachineState
import id.my.aurely.shared.domain.player.PlaybackCoordinator
import id.my.aurely.shared.domain.player.PlaybackMachine
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.upcomingTracks
import id.my.aurely.shared.domain.player.PodcastQueueKnowledge
import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.PlaybackSpeedController
import id.my.aurely.shared.domain.player.SPEED_MAX
import id.my.aurely.shared.domain.player.PlayerSnapshot
import id.my.aurely.shared.domain.player.RadioController
import id.my.aurely.shared.domain.player.RadioFinder
import id.my.aurely.shared.domain.player.SimilarTrackSource
import id.my.aurely.shared.domain.player.SmartShuffle
import id.my.aurely.shared.domain.player.SwitchableShuffle
import id.my.aurely.shared.domain.player.SystemEvent
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.playerui.MiniModeController
import id.my.aurely.shared.playerui.MiniSide
import id.my.aurely.shared.domain.player.clampSpeed
import id.my.aurely.shared.domain.player.playCountsOf
import id.my.aurely.shared.domain.player.engine.AudioSourceResolver
import id.my.aurely.shared.domain.player.engine.CoroutinePlaybackEffectRunner
import id.my.aurely.shared.domain.player.engine.EngineGain
import id.my.aurely.shared.domain.player.engine.GainFader
import id.my.aurely.shared.domain.player.engine.Media3PlaybackEngine
import id.my.aurely.shared.domain.player.engine.RecentPlayRecorder
import id.my.aurely.shared.domain.player.focus.AndroidAudioActivityProbe
import id.my.aurely.shared.domain.player.focus.AndroidAudioFocusPort
import id.my.aurely.shared.domain.player.focus.AudioFocusController
import id.my.aurely.shared.domain.player.focus.FocusGuardedEffectRunner
import id.my.aurely.shared.domain.player.lifecycle.AppForegroundTracker
import id.my.aurely.shared.domain.player.proxy.LocalStreamProxy
import id.my.aurely.shared.domain.player.sleep.SleepTimerController
import id.my.aurely.shared.domain.player.service.NowPlaying
import id.my.aurely.shared.domain.player.service.WakeLockHolder
import id.my.aurely.shared.domain.player.service.nowPlayingOf
import id.my.aurely.shared.domain.player.service.restoreSavedSession
import id.my.aurely.shared.domain.player.service.shouldStartService
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.repository.PlayerSessionRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.ListenSignalStore
import id.my.aurely.shared.home.ListenTracker
import id.my.aurely.shared.together.isGuestLockedAction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackHost(
    context: Context,
    resolver: AudioSourceResolver,
    private val sessions: PlayerSessionRepository,
    library: LibraryRepository,
    playLog: PlayLogRepository,
    private val networkStatus: NetworkStatus,
    private val streamProxy: LocalStreamProxy,
    similarSource: SimilarTrackSource?,
    onSourceRejected: (ResolvedAudio) -> Unit,
    private val settings: KeyValueStore,
    private val clock: Clock,
    private val logger: Logger,
    private val episodeIdentities: suspend () -> Set<String> = { emptySet() },
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val localEngine =
        Media3PlaybackEngine(
            app,
            scope,
            proxyUrlFor = streamProxy::proxyUrlFor,
            onSourceRejected = onSourceRejected,
            keepCacheOnEnd = {
                val state = coordinator.state
                state.repeat == id.my.aurely.shared.domain.player.RepeatMode.One ||
                    (state.repeat == id.my.aurely.shared.domain.player.RepeatMode.Once && !state.repeatingOnce)
            },
        )

    private val upnpHttp = id.my.aurely.app.cast.SocketUpnpHttp()
    private val remoteEngine =
        id.my.aurely.shared.cast.RemoteRendererEngine(
            scope = scope,
            http = upnpHttp,
            nowMs = { SystemClock.elapsedRealtime() },
            relayUrl = { audio, host -> streamProxy.lanUrlFor(audio, host) },
            metaProvider = {
                coordinator.state.playback.currentTrack?.let {
                    id.my.aurely.shared.cast.UpnpTrackMeta(it.title, it.artistText, it.album, it.coverUrl)
                }
            },
        )

    private val engine =
        id.my.aurely.shared.cast.SwitchablePlaybackEngine(
            local = localEngine,
            remote = remoteEngine,
            localPosition = localEngine::livePositionSeconds,
        )

    val castSettingsModel: id.my.aurely.app.cast.CastSettingsModel =
        id.my.aurely.app.cast.CastSettingsModel(
            scope = scope,
            engine = engine,
            saved = id.my.aurely.shared.cast.SavedRendererStore(settings),
            scan = { id.my.aurely.app.cast.UpnpScanner(app, upnpHttp).scan() },
        )
    private val wake = WakeLockHolder(PowerManagerWakeLockPort(app)) { SystemClock.elapsedRealtime() }

    private var smartShuffleOn = false
    private var playCounts: Map<String, Int> = emptyMap()

    private var radioAuto = true
    private val radioNothingFoundFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val radioNothingFound: SharedFlow<Unit> = radioNothingFoundFlow

    val dislikes = id.my.aurely.shared.domain.player.DislikedTracks(settings)

    val podcastBookmarks = id.my.aurely.shared.domain.player.PodcastBookmarks(settings)

    suspend fun bookmarkHere(track: Track): Int? {
        if (coordinator.state.playback.currentTrack?.id != track.id) return null
        val at = livePositionSeconds().toInt().coerceAtLeast(0)
        podcastBookmarks.add(track, at, "", clock.nowMs())
        return at
    }

    private val radio =
        RadioController(
            scope = scope,
            finder =
                RadioFinder(
                    online = similarSource,
                    keepOnlineOrder = true,
                    history = { playLog.entries().first().map { it.track } },
                    blocked = { dislikes.keySet() },
                ),
            dispatch = { coordinator.dispatch(it) },
            autoEnabled = { radioAuto },
            onNothingFound = { radioNothingFoundFlow.tryEmit(Unit) },
        )

    private val gain = EngineGain(engine::setVolume)
    private val fader = GainFader(scope, gain, clock)

    val sleepTimer =
        SleepTimerController(
            scope = scope,
            clock = clock,
            pause = { coordinator.dispatch(UserAction.Pause) },
            startFade = fader::fadeOut,
            cancelFade = fader::cancel,
            setStopAfterTrack = { coordinator.dispatch(UserAction.SetStopAfterTrack(it)) },
            onEvent = ::recordSleepEvent,
            trackRemainingMs = {
                val st = coordinator.state
                val duration = st.durationSeconds
                if (duration == null || duration <= 0.0) null else ((duration - st.positionSeconds).coerceAtLeast(0.0) * 1000).toLong()
            },
        )

    val sleepLog = id.my.aurely.shared.domain.player.sleep.SleepLog(settings)

    private fun recordSleepEvent(event: id.my.aurely.shared.domain.player.sleep.SleepTimerEvent) {
        val track = coordinator.state.playback.currentTrack
        val now = clock.nowMs()
        scope.launch {
            when (event) {
                is id.my.aurely.shared.domain.player.sleep.SleepTimerEvent.Started ->
                    sleepLog.started(event.minutes, track, now, expectedEndMs = event.trackEndsInMs?.let { now + it })
                is id.my.aurely.shared.domain.player.sleep.SleepTimerEvent.Extended -> sleepLog.extended(event.minutes)
                id.my.aurely.shared.domain.player.sleep.SleepTimerEvent.Fired -> sleepLog.fired(track, now)
                id.my.aurely.shared.domain.player.sleep.SleepTimerEvent.Cancelled -> sleepLog.cancelled()
            }
        }
    }

    private val sleepShake =
        SleepShakeListener(app, nowMs = { clock.nowMs() }) {
            sleepTimer.extend(id.my.aurely.shared.domain.player.sleep.SLEEP_SHAKE_EXTEND_MIN)
        }

    val speed = PlaybackSpeedController(settings, engine::setSpeed)

    val skipSilence = id.my.aurely.shared.domain.player.SkipSilenceController(settings, engine::setSkipSilence)

    val volumeBoost = VolumeBoostController(scope, settings, VolumeBoostEngine()) { engine.audioSessionId }

    val miniMode = MiniModeController(settings)

    fun setMiniCollapsed(collapsed: Boolean) {
        scope.launch { miniMode.setCollapsed(collapsed) }
    }

    fun setMiniSide(side: MiniSide) {
        scope.launch { miniMode.setSide(side) }
    }

    private lateinit var coordinator: PlaybackCoordinator

    private val focus =
        AudioFocusController(
            scope = scope,
            port = AndroidAudioFocusPort(app),
            probe = AndroidAudioActivityProbe(app),
            dispatch = { coordinator.dispatch(it) },
            isInterrupted = { coordinator.state.interruption != null },
            setEngineVolume = gain::setDuck,
            elapsedMs = { SystemClock.elapsedRealtime() },
            onHoldWake = wake::holdFor,
            onGaveUp = ::giveUp,
        )

    private val listenTracker = ListenTracker()
    private val listenSignals = ListenSignalStore(settings)
    private val playTimeLog = id.my.aurely.shared.home.PlayTimeLog(settings)

    private val recorder =
        object : RecentPlayRecorder {
            override suspend fun record(track: Track) {
                listenTracker.onStartTimed(track, clock.nowMs())?.let { done ->
                    withContext(Dispatchers.Default) {
                        if (done.outcome != id.my.aurely.shared.home.ListenOutcome.Unknown) listenSignals.add(done.track, done.outcome)
                        playTimeLog.add(
                            id.my.aurely.shared.home.PlayTimeEntry(done.startedAt, id.my.aurely.shared.domain.history.recentKey(done.track), done.listenedMs),
                        )
                    }
                }
                library.addRecent(track, null, null)
                playLog.record(PlayLogEntry(track, clock.nowMs(), false))
            }
        }

    private val runner = CoroutinePlaybackEffectRunner(scope, engine, resolver, sessions, recorder, clock, warmNextAfterMs = 4_000L)

    private var serviceRequested = false

    private var restoreRequested = false

    private val foreground = AppForegroundTracker(scope, { coordinator.dispatch(it) })

    private val onlineEdges = DistinctOnline(initial = true) { coordinator.dispatch(SystemEvent.NetworkChanged(it)) }

    private val networkWatcher =
        AndroidNetworkWatcher(app, networkStatus) { online -> scope.launch { onlineEdges.report(online) } }

    init {
        coordinator =
            PlaybackCoordinator(
                machine =
                    PlaybackMachine(
                        shuffle = SwitchableShuffle({ smartShuffleOn }, SmartShuffle({ playCounts })),
                    ),
                clock = clock,
                initial = MachineState(),
                runner = FocusGuardedEffectRunner(runner, focus),
            )
        runner.bind(coordinator)
        runner.start()
        scope.launch { coordinator.snapshot.collect { onSnapshot() } }
        scope.launch {
            var wasArmed = false
            coordinator.snapshot.collect { snap ->
                val armed = snap.queueState.stopAfterTrack
                if (wasArmed && !armed) {
                    if (snap.state.status == id.my.aurely.shared.domain.player.PlaybackStatus.Ended) {
                        sleepTimer.trackEndReached()
                    } else {
                        sleepTimer.trackEndAbandoned()
                    }
                }
                wasArmed = armed
            }
        }
        networkWatcher.start()
        onlineEdges.report(networkStatus.isOnline())
        scope.launch { setAutoResumeEnabled(readAutoResume(settings.get(ENGINE_SETTINGS_KEY))) }
        scope.launch { smartShuffleOn = readSmartShuffle(settings.get(SMART_SHUFFLE_KEY)) }
        scope.launch {
            playLog.entries().collect { entries ->
                val counts = withContext(Dispatchers.Default) { playCountsOf(entries) }
                playCounts = counts
            }
        }
        scope.launch { radioAuto = readRadioAuto(settings.get(RADIO_SETTINGS_KEY)) }
        scope.launch { sleepTimer.endsAtMs.collect { sleepShake.setActive(it != null) } }
        scope.launch { speed.restore() }
        scope.launch { skipSilence.restore() }
        scope.launch { dislikes.restore() }
        scope.launch { miniMode.restore() }
        scope.launch { coordinator.snapshot.collect { radio.onSnapshot(it) } }
        scope.launch {
            var lastId: String? = "\u0000"
            coordinator.snapshot.collect { snap ->
                val id = snap.state.currentTrack?.id?.value
                if (id != lastId) {
                    lastId = id
                    PodcastQueueKnowledge.identities =
                        try {
                            episodeIdentities()
                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            PodcastQueueKnowledge.identities
                        }
                }
            }
        }
    }

    val snapshot: StateFlow<PlayerSnapshot> get() = coordinator.snapshot

    val state: MachineState get() = coordinator.state

    fun livePositionSeconds(): Double {
        val s = coordinator.state
        return (if (s.engineLoaded) engine.livePositionSeconds() else null) ?: s.positionSeconds
    }

    fun nudgeSpeed(factor: Float) = engine.setSpeed(clampSpeed(speed.speed.value * factor))

    private var holdingFast = false

    fun holdFast(on: Boolean) {
        if (on && transportLocked) return
        holdingFast = on
        if (on) engine.setSpeed(SPEED_MAX) else nudgeSpeed(1f)
    }

    fun effectiveSpeed(): Float = if (holdingFast) SPEED_MAX else speed.speed.value

    fun skipBy(seconds: Int) {
        var target = (livePositionSeconds() + seconds).coerceAtLeast(0.0)
        val duration = coordinator.state.durationSeconds
        if (duration != null && duration > 0.0) target = target.coerceAtMost(duration)
        dispatch(UserAction.Seek(target))
    }

    fun castActive(): Boolean = engine.castState.value.device != null

    private var transportLocked = false

    private var guestControlSink: ((PlayerEvent) -> Unit)? = null

    fun setGuestControlSink(sink: ((PlayerEvent) -> Unit)?) {
        guestControlSink = sink
    }

    fun setTransportLocked(locked: Boolean) {
        transportLocked = locked
        if (!locked) setGuestMuted(false)
    }

    private val userPlayTickState = MutableStateFlow(0)

    val userPlayTick: StateFlow<Int> = userPlayTickState.asStateFlow()

    private val guestMutedState = MutableStateFlow(false)
    val guestMuted: StateFlow<Boolean> = guestMutedState.asStateFlow()

    fun toggleGuestMute() {
        if (transportLocked) setGuestMuted(!guestMutedState.value)
    }

    private fun setGuestMuted(muted: Boolean) {
        guestMutedState.value = muted
        gain.setMuted(muted)
    }

    fun dispatch(event: PlayerEvent) {
        if (event is UserAction.PlayQueue) userPlayTickState.value += 1
        if (transportLocked && event is UserAction.PlayQueue) {
            requestGuestExit { coordinator.dispatch(event) }
            return
        }
        if (transportLocked && isGuestLockedAction(event)) {
            guestControlSink?.invoke(event)
            return
        }
        if (event is UserAction.TogglePlayPause || event is UserAction.Pause || event is UserAction.Resume) {
            localEngine.armTransportFade()
        }
        if (event is UserAction.Next) armSkipBlend()
        val target = skipTarget(event)
        if (target != null && runner.isPrepared(target)) armSkipBlend()
        coordinator.dispatch(event)
    }

    private fun skipTarget(event: PlayerEvent): id.my.aurely.shared.domain.track.Track? {
        val state = coordinator.state
        if (state.crossfadeSeconds <= 0 || state.playback.status != id.my.aurely.shared.domain.player.PlaybackStatus.Playing) return null
        val p = state.playback
        val target =
            when (event) {
                is UserAction.PlayQueue -> event.queue.getOrNull(event.index).takeIf { event.startAtSeconds <= 0.0 }
                is UserAction.PlayQueueItem -> p.queue.getOrNull(event.index)
                UserAction.Previous ->
                    id.my.aurely.shared.domain.player
                        .previousIndex(p.queue.size, p.currentIndex, p.shuffleOrder)
                        ?.let { p.queue.getOrNull(it) }
                else -> null
            }
        return target?.takeIf { it.id != p.currentTrack?.id }
    }

    private fun armSkipBlend() {
        val seconds = coordinator.state.crossfadeSeconds
        if (seconds <= 0) return
        localEngine.armCrossfade(minOf(seconds * 1000L, SKIP_BLEND_MAX_MS))
    }

    class GuestExitRequest(
        val proceed: () -> Unit,
    )

    private val guestExitRequestState = MutableStateFlow<GuestExitRequest?>(null)
    val guestExitRequest: StateFlow<GuestExitRequest?> = guestExitRequestState.asStateFlow()

    fun requestGuestExit(proceed: () -> Unit) {
        guestExitRequestState.value = GuestExitRequest(proceed)
    }

    fun clearGuestExitRequest() {
        guestExitRequestState.value = null
    }

    fun requestStop() {
        if (transportLocked) requestGuestExit { coordinator.dispatch(UserAction.Stop) } else dispatch(UserAction.Stop)
    }

    fun dispatchSystem(event: PlayerEvent) = coordinator.dispatch(event)

    fun setDisliked(
        track: Track,
        disliked: Boolean,
    ) {
        scope.launch {
            dislikes.set(track, disliked)
            if (disliked && coordinator.state.playback.currentTrack?.id == track.id) coordinator.dispatch(UserAction.Next)
            radio.refresh()
        }
    }

    fun startRadio(seed: Track) {
        if (transportLocked) {
            requestGuestExit { beginRadioNow(seed) }
            return
        }
        beginRadioNow(seed)
    }

    private fun beginRadioNow(seed: Track) {
        radio.beginRadio(seed)
        val playback = coordinator.state.playback
        if (playback.currentTrack?.id != seed.id) {
            coordinator.dispatch(UserAction.PlayQueue(listOf(seed), 0))
            return
        }
        repeat(upcomingTracks(playback.queue, playback.currentIndex, playback.shuffleOrder).size) {
            coordinator.dispatch(UserAction.RemoveUpcoming(0))
        }
        if (coordinator.state.playback.status == PlaybackStatus.Paused) coordinator.dispatch(UserAction.Resume)
        scope.launch { radio.refresh() }
    }

    fun nowPlaying(): NowPlaying = nowPlayingOf(coordinator.state, coordinator.snapshot.value.queueState)

    val isWaitingForInterruption: Boolean get() = focus.isWaitingForInterruption

    fun setAutoResumeEnabled(enabled: Boolean) = focus.setAutoResumeEnabled(enabled)

    fun setRadioAutoEnabled(enabled: Boolean) {
        radioAuto = enabled
        scope.launch { radio.refresh() }
    }

    fun setSmartShuffleEnabled(enabled: Boolean) {
        smartShuffleOn = enabled
    }

    val audioSessionId: Int? get() = engine.audioSessionId

    fun restoreSession() {
        if (restoreRequested) return
        restoreRequested = true
        scope.launch { restoreSavedSession(sessions) { coordinator.dispatch(it) } }
    }

    fun activityStarted() = foreground.activityStarted()

    fun activityStopped() = foreground.activityStopped()

    fun onTick() = wake.refresh()

    fun onServiceStopped() {
        serviceRequested = false
        focus.release()
        wake.releaseAll()
    }

    private fun onSnapshot() {
        val now = nowPlaying()
        wake.setPlaying(now.playing)
        if (shouldStartService(now.hasMedia, now.playing)) ensureService()
    }

    private fun giveUp() {
        coordinator.dispatch(UserAction.Stop)
    }

    private fun ensureService() {
        if (serviceRequested) return
        serviceRequested = true
        val intent = Intent(app, PlaybackService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        } catch (e: RuntimeException) {
            serviceRequested = false
            logger.warn("PlaybackService could not be started", e)
        }
    }
}

private const val SKIP_BLEND_MAX_MS = 1_500L

