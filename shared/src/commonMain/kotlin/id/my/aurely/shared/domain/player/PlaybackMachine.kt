package id.my.aurely.shared.domain.player

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.audio.avoidKey

data class Interruption(
    val resumeWanted: Boolean,
    val atMs: Long,
)

enum class NetworkWait { Resolve, Reload }

data class MachineState(
    val playback: PlaybackState = PlaybackState(),
    val shuffleEnabled: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val repeatingOnce: Boolean = false,
    val stopAfterTrack: Boolean = false,
    val crossfadeSeconds: Int = DEFAULT_CROSSFADE_S,
    val wantsPlaying: Boolean = false,
    val epoch: Long = 0,
    val playId: Long = 0,
    val resolveFailures: Int = 0,
    val linkRetries: Int = 0,
    val trackRetries: Int = 0,
    val retryAtSeconds: Double? = null,
    val mismatchRetries: Int = 0,
    val avoid: Set<AudioSourceId> = emptySet(),
    val startAtSeconds: Double = 0.0,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val seekable: Boolean = false,
    val engineLoaded: Boolean = false,
    val waiting: Boolean = false,
    val online: Boolean = true,
    val networkWait: NetworkWait? = null,
    val pausedAtMs: Long? = null,
    val lastEndedAtMs: Long? = null,
    val interruption: Interruption? = null,
    val recordedPlayId: Long = -1,
    val preloadedPlayId: Long = -1,
    val foreground: Boolean = true,
) {
    val status: PlaybackStatus get() = playback.status
}

data class Transition(
    val state: MachineState,
    val effects: List<PlaybackEffect> = emptyList(),
)

fun MachineState.queueState(crossfadeSupported: Boolean = true): PlayerQueueState {
    val p = playback
    return PlayerQueueState(
        hasPrevious = previousIndex(p.queue.size, p.currentIndex, p.shuffleOrder) != null,
        hasNext = nextIndex(p.queue.size, p.currentIndex, p.shuffleOrder) != null,
        shuffle = shuffleEnabled,
        repeat = repeat,
        repeatingOnce = repeatingOnce,
        stopAfterTrack = stopAfterTrack,
        crossfadeSeconds = crossfadeSeconds,
        crossfadeSupported = crossfadeSupported,
    )
}

fun MachineState.snapshot(crossfadeSupported: Boolean = true): PlayerSnapshot =
    PlayerSnapshot(playback, queueState(crossfadeSupported))

fun MachineState.toPrefs(): PlayerPrefs = PlayerPrefs(shuffleEnabled, repeat, crossfadeSeconds)

class PlaybackMachine(
    private val shuffle: ShuffleStrategy = PlainShuffle(),
    private val restartQueueWhenFinished: Boolean = false,
) {
    fun reduce(
        state: MachineState,
        event: PlayerEvent,
        nowMs: Long,
    ): Transition =
        when (event) {
            is UserAction -> user(state, event, nowMs)
            is EngineEvent -> engine(state, event, nowMs)
            is ResolverEvent -> resolver(state, event)
            is SystemEvent -> system(state, event, nowMs)
            is TimerFired -> timer(state, event, nowMs)
        }

    private fun user(
        s: MachineState,
        a: UserAction,
        now: Long,
    ): Transition =
        when (a) {
            is UserAction.PlayQueue -> playQueue(s, a)
            is UserAction.PlayQueueItem -> {
                val p = s.playback
                if (!isValidIndex(p.queue.size, a.index)) Transition(s) else startTrack(s, a.index, 0.0, repeatingOnce = false)
            }
            UserAction.Pause -> pause(s, now)
            UserAction.Resume -> resume(s, now)
            UserAction.TogglePlayPause ->
                when (s.status) {
                    PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Playing, PlaybackStatus.Buffering ->
                        pause(s, now)
                    PlaybackStatus.Paused, PlaybackStatus.Ended, PlaybackStatus.Error -> resume(s, now)
                    PlaybackStatus.Idle -> Transition(s)
                }
            is UserAction.Seek -> seek(s, a.seconds, now)
            UserAction.Next ->
                nextIndex(s.playback.queue.size, s.playback.currentIndex, s.playback.shuffleOrder)
                    ?.let { startTrack(s, it, 0.0, repeatingOnce = false) } ?: Transition(s)
            UserAction.Previous -> previous(s)
            UserAction.Retry -> if (s.status == PlaybackStatus.Error) restartCurrent(s, s.positionSeconds) else Transition(s)
            UserAction.Stop -> stop(s)
            is UserAction.AddToQueue -> addToQueueAction(s, a)
            is UserAction.MoveUpcoming ->
                moveUpcoming(snapshotOf(s), a.from, a.to)?.let { applyEdit(s, it) } ?: Transition(s)
            is UserAction.RemoveUpcoming ->
                removeUpcoming(snapshotOf(s), a.at)?.let { applyEdit(s, it) } ?: Transition(s)
            UserAction.ToggleShuffle -> toggleShuffle(s)
            UserAction.CycleRepeat ->
                persist(s.copy(repeat = s.repeat.next(), repeatingOnce = false))
            is UserAction.SetStopAfterTrack -> Transition(s.copy(stopAfterTrack = a.enabled))
            is UserAction.SetCrossfade -> persist(s.copy(crossfadeSeconds = sanitizeCrossfadeSeconds(a.seconds)))
            is UserAction.RestoreSession -> restore(s, a)
        }

    private fun playQueue(
        s: MachineState,
        a: UserAction.PlayQueue,
    ): Transition {
        if (a.queue.isEmpty() || !isValidIndex(a.queue.size, a.index)) return Transition(s)
        val (queue, index) = sameKindQueue(a.queue, a.index)
        val order = if (s.shuffleEnabled) shuffle.order(queue, index) else null
        val base = s.copy(playback = s.playback.copy(queue = queue, shuffleOrder = order))
        return startTrack(base, index, a.startAtSeconds.coerceAtLeast(0.0), repeatingOnce = false)
    }

    private fun addToQueueAction(
        s: MachineState,
        a: UserAction.AddToQueue,
    ): Transition {
        val edit = addToQueue(snapshotOf(s), a.track, a.position, a.fromSearch)
        return when (edit.result) {
            QueueAddResult.Started -> {
                val base = s.copy(playback = s.playback.copy(queue = edit.queue, shuffleOrder = null))
                startTrack(base, 0, 0.0, repeatingOnce = false)
            }
            QueueAddResult.Added, QueueAddResult.Moved -> applyEdit(s, edit)
            else -> Transition(s)
        }
    }

    private fun snapshotOf(s: MachineState) = QueueSnapshot(s.playback.queue, s.playback.currentIndex, s.playback.shuffleOrder)

    private fun applyEdit(
        s: MachineState,
        e: QueueEdit,
    ): Transition =
        persist(
            s.copy(
                playback = s.playback.copy(queue = e.queue, currentIndex = e.index, shuffleOrder = e.shuffleOrder),
            ),
        )

    private fun toggleShuffle(s: MachineState): Transition {
        val enabled = !s.shuffleEnabled
        val p = s.playback
        val current = p.currentIndex
        val canShuffle = enabled && current != null && isValidIndex(p.queue.size, current)
        val order = if (canShuffle && current != null) shuffle.order(p.queue, current) else null
        return persist(s.copy(shuffleEnabled = enabled, playback = p.copy(shuffleOrder = order)))
    }

    private fun restore(
        s: MachineState,
        a: UserAction.RestoreSession,
    ): Transition {
        if (s.status != PlaybackStatus.Idle) return Transition(s)
        val sess = a.session
        if (sess.queue.isEmpty() || !isValidIndex(sess.queue.size, sess.index)) return Transition(s)
        val (restoredQueue, restoredIndex) = sameKindQueue(sess.queue, sess.index)
        val trimmed = restoredQueue.size != sess.queue.size
        val track = restoredQueue[restoredIndex]
        val ns =
            s.copy(
                playback =
                    PlaybackState(
                        status = PlaybackStatus.Paused,
                        currentTrack = track,
                        queue = restoredQueue,
                        currentIndex = restoredIndex,
                        shuffleOrder = if (trimmed) null else sess.shuffleOrder,
                    ),
                shuffleEnabled = a.prefs.shuffle,
                repeat = a.prefs.repeat,
                crossfadeSeconds = sanitizeCrossfadeSeconds(a.prefs.crossfadeSeconds),
                wantsPlaying = false,
                epoch = s.epoch + 1,
                playId = s.playId + 1,
                startAtSeconds = sess.positionSeconds,
                positionSeconds = sess.positionSeconds,
                durationSeconds = track.durationSeconds?.toDouble(),
                seekable = false,
                engineLoaded = false,
            )
        return Transition(ns)
    }

    private fun cancelAll(): List<PlaybackEffect> = TimerKind.entries.map { PlaybackEffect.CancelTimer(it) }

    private fun startTrack(
        s: MachineState,
        index: Int,
        startAt: Double,
        repeatingOnce: Boolean,
    ): Transition {
        val track = s.playback.queue[index]
        val epoch = s.epoch + 1
        val ns =
            s.copy(
                playback =
                    s.playback.copy(
                        status = PlaybackStatus.Resolving,
                        currentTrack = track,
                        currentIndex = index,
                        resolvedAudio = null,
                        error = null,
                    ),
                repeatingOnce = repeatingOnce,
                wantsPlaying = true,
                epoch = epoch,
                playId = s.playId + 1,
                resolveFailures = 0,
                linkRetries = 0,
                trackRetries = 0,
                mismatchRetries = 0,
                avoid = emptySet(),
                startAtSeconds = startAt,
                positionSeconds = startAt,
                durationSeconds = track.durationSeconds?.toDouble(),
                seekable = false,
                engineLoaded = false,
                waiting = false,
                networkWait = null,
                pausedAtMs = null,
                interruption = null,
            )
        val effects = buildList {
            addAll(cancelAll())
            if (s.engineLoaded) add(PlaybackEffect.EngineStop)
            add(PlaybackEffect.Resolve(epoch, track, emptySet()))
            add(PlaybackEffect.PersistSession)
        }
        return Transition(ns, effects)
    }

    private fun restartCurrent(
        s: MachineState,
        startAt: Double,
    ): Transition {
        val idx = s.playback.currentIndex
        if (!isValidIndex(s.playback.queue.size, idx) || idx == null) return Transition(s)
        return startTrack(s, idx, startAt, repeatingOnce = s.repeatingOnce)
    }

    private fun reResolve(
        s: MachineState,
        startAt: Double,
        extraAvoid: Set<AudioSourceId> = emptySet(),
        keepTrackRetries: Boolean = false,
        keepLinkRetries: Boolean = false,
    ): Transition {
        val track = s.playback.currentTrack ?: return Transition(s)
        val epoch = s.epoch + 1
        val avoid = s.avoid + extraAvoid
        val ns =
            s.copy(
                playback = s.playback.copy(status = PlaybackStatus.Resolving, resolvedAudio = null, error = null),
                wantsPlaying = true,
                epoch = epoch,
                resolveFailures = 0,
                linkRetries = if (keepLinkRetries) s.linkRetries else 0,
                trackRetries = if (keepTrackRetries) s.trackRetries else 0,
                avoid = avoid,
                startAtSeconds = startAt,
                positionSeconds = startAt,
                engineLoaded = false,
                waiting = false,
                networkWait = null,
                pausedAtMs = null,
                interruption = null,
            )
        val effects = buildList {
            addAll(cancelAll())
            if (s.engineLoaded) add(PlaybackEffect.EngineStop)
            add(PlaybackEffect.Resolve(epoch, track, avoid))
        }
        return Transition(ns, effects)
    }

    private fun pause(
        s: MachineState,
        now: Long,
    ): Transition {
        val p = s.playback
        return when (s.status) {
            PlaybackStatus.Resolving ->
                Transition(
                    s.copy(
                        playback = p.copy(status = PlaybackStatus.Paused, resolvedAudio = null),
                        wantsPlaying = false,
                        epoch = s.epoch + 1,
                        engineLoaded = false,
                        networkWait = null,
                        pausedAtMs = now,
                        interruption = null,
                    ),
                    cancelAll() + PlaybackEffect.PersistSession,
                )
            PlaybackStatus.Loading, PlaybackStatus.Playing, PlaybackStatus.Buffering ->
                Transition(
                    s.copy(
                        playback = p.copy(status = PlaybackStatus.Paused),
                        wantsPlaying = false,
                        waiting = false,
                        networkWait = null,
                        pausedAtMs = now,
                        interruption = null,
                    ),
                    cancelAll() + PlaybackEffect.EnginePause + PlaybackEffect.PersistSession,
                )
            else -> Transition(s)
        }
    }

    private fun resume(
        s: MachineState,
        now: Long,
    ): Transition =
        when (s.status) {
            PlaybackStatus.Paused -> resumePaused(s, now)
            PlaybackStatus.Ended -> restartCurrent(s, 0.0)
            PlaybackStatus.Error -> restartCurrent(s, s.positionSeconds)
            PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Buffering, PlaybackStatus.Playing ->
                Transition(s.copy(wantsPlaying = true))
            PlaybackStatus.Idle -> Transition(s)
        }

    private fun resumePaused(
        s: MachineState,
        now: Long,
    ): Transition {
        val stale = s.pausedAtMs?.let { now - it > PlaybackPolicy.STALE_PAUSE_MS } ?: false
        if (!s.engineLoaded || s.playback.resolvedAudio == null || stale) {
            return reResolve(s, s.positionSeconds)
        }
        val ns =
            s.copy(
                playback = s.playback.copy(status = PlaybackStatus.Loading),
                wantsPlaying = true,
                pausedAtMs = null,
                interruption = null,
                waiting = false,
            )
        return Transition(
            ns,
            listOf(
                PlaybackEffect.EnginePlay,
                PlaybackEffect.StartTimer(TimerKind.LoadTimeout, s.epoch, PlaybackPolicy.LOAD_TIMEOUT_MS),
            ),
        )
    }

    private fun seek(
        s: MachineState,
        seconds: Double,
        now: Long,
    ): Transition {
        if (seconds.isNaN()) return Transition(s)
        val target = seconds.coerceAtLeast(0.0)
        when (s.status) {
            PlaybackStatus.Paused ->
                if (!s.engineLoaded) {
                    val dur = s.durationSeconds
                    val t = if (dur != null) minOf(target, dur) else target
                    return Transition(s.copy(positionSeconds = t, startAtSeconds = t))
                }
            PlaybackStatus.Playing, PlaybackStatus.Buffering, PlaybackStatus.Loading -> Unit
            else -> return Transition(s)
        }
        if (!s.seekable || !s.engineLoaded) return Transition(s)
        val dur = s.durationSeconds
        if (dur != null && target >= dur) return trackEnded(s.copy(lastEndedAtMs = now), now)
        return Transition(s.copy(positionSeconds = target), listOf(PlaybackEffect.EngineSeek(target)))
    }

    private fun previous(s: MachineState): Transition {
        val p = s.playback
        val idx = p.currentIndex
        if (!isValidIndex(p.queue.size, idx)) return Transition(s)
        val canSeekBack = s.engineLoaded && s.seekable
        if (s.positionSeconds > PlaybackPolicy.PREVIOUS_RESTART_SECONDS && canSeekBack) {
            return Transition(s.copy(positionSeconds = 0.0), listOf(PlaybackEffect.EngineSeek(0.0)))
        }
        val prev = previousIndex(p.queue.size, idx, p.shuffleOrder)
        if (prev != null) return startTrack(s, prev, 0.0, repeatingOnce = false)
        return if (canSeekBack) {
            Transition(s.copy(positionSeconds = 0.0), listOf(PlaybackEffect.EngineSeek(0.0)))
        } else {
            restartCurrent(s, 0.0)
        }
    }

    private fun stop(s: MachineState): Transition {
        val fresh =
            MachineState(
                shuffleEnabled = s.shuffleEnabled,
                repeat = s.repeat,
                crossfadeSeconds = s.crossfadeSeconds,
                stopAfterTrack = false,
                epoch = s.epoch + 1,
                playId = s.playId + 1,
                online = s.online,
                foreground = s.foreground,
            )
        return Transition(fresh, cancelAll() + PlaybackEffect.EngineStop + PlaybackEffect.ClearSession)
    }

    private fun persist(s: MachineState): Transition = Transition(s, listOf(PlaybackEffect.PersistSession))

    private fun resolver(
        s: MachineState,
        e: ResolverEvent,
    ): Transition {
        if (e.requestId != s.epoch || s.status != PlaybackStatus.Resolving) return Transition(s)
        return when (e) {
            is ResolverEvent.Resolved -> {
                val loadId = s.epoch + 1
                val dur = s.durationSeconds ?: e.audio.probedDurationSeconds
                val startAt =
                    if (dur != null && s.startAtSeconds >= dur - PlaybackPolicy.RESUME_END_MARGIN_SECONDS) {
                        0.0
                    } else {
                        s.startAtSeconds
                    }
                val ns =
                    s.copy(
                        playback = s.playback.copy(status = PlaybackStatus.Loading, resolvedAudio = e.audio, error = null),
                        epoch = loadId,
                        durationSeconds = dur,
                        engineLoaded = true,
                        waiting = false,
                        networkWait = null,
                    )
                Transition(
                    ns,
                    listOf(
                        PlaybackEffect.CancelTimer(TimerKind.NetworkWait),
                        PlaybackEffect.CancelTimer(TimerKind.ResolveRetry),
                        PlaybackEffect.Load(loadId, e.audio, startAt, autoplay = true),
                        PlaybackEffect.StartTimer(TimerKind.LoadTimeout, loadId, PlaybackPolicy.LOAD_TIMEOUT_MS),
                    ),
                )
            }
            is ResolverEvent.Failed -> resolveFailed(s, e)
            is ResolverEvent.Rejected -> {
                val used = s.mismatchRetries + 1
                if (used > PlaybackPolicy.MISMATCH_RETRY_MAX) {
                    fail(s, e.code)
                } else {
                    val avoid = s.avoid + listOfNotNull(e.source)
                    Transition(
                        s.copy(mismatchRetries = used, avoid = avoid),
                        listOf(
                            PlaybackEffect.StartTimer(
                                TimerKind.ResolveRetry,
                                s.epoch,
                                PlaybackPolicy.MISMATCH_RETRY_DELAY_MS,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun resolveFailed(
        s: MachineState,
        e: ResolverEvent.Failed,
    ): Transition {
        if (e.code == PlayerErrorCode.Network && !s.online) {
            return Transition(
                s.copy(networkWait = NetworkWait.Resolve),
                listOf(PlaybackEffect.StartTimer(TimerKind.NetworkWait, s.epoch, PlaybackPolicy.WAIT_ONLINE_MAX_MS)),
            )
        }
        if (e.code in TERMINAL_CODES) return fail(s, e.code)
        val failures = s.resolveFailures + 1
        if (failures >= PlaybackPolicy.RESOLVE_MAX_ATTEMPTS) return fail(s, e.code)
        return Transition(
            s.copy(resolveFailures = failures),
            listOf(
                PlaybackEffect.StartTimer(TimerKind.ResolveRetry, s.epoch, PlaybackPolicy.resolveRetryDelayMs(failures)),
            ),
        )
    }

    private fun fail(
        s: MachineState,
        code: PlayerErrorCode,
    ): Transition =
        Transition(
            s.copy(
                playback = s.playback.copy(status = PlaybackStatus.Error, error = MvError.Playback(code)),
                wantsPlaying = false,
                epoch = s.epoch + 1,
                engineLoaded = false,
                waiting = false,
                networkWait = null,
            ),
            cancelAll() + PlaybackEffect.EngineStop + PlaybackEffect.PersistSession,
        )

    private fun engine(
        s: MachineState,
        e: EngineEvent,
        now: Long,
    ): Transition {
        if (e.loadId != s.epoch) return Transition(s)
        return when (e) {
            is EngineEvent.Time -> engineTime(s, e)
            is EngineEvent.Playing -> enginePlaying(s)
            is EngineEvent.Waiting -> engineWaiting(s)
            is EngineEvent.Paused ->
                if (s.wantsPlaying && s.status in LIVE_STATUSES) {
                    Transition(
                        s.copy(
                            playback = s.playback.copy(status = PlaybackStatus.Paused),
                            wantsPlaying = false,
                            waiting = false,
                            pausedAtMs = now,
                        ),
                        cancelAll() + PlaybackEffect.PersistSession,
                    )
                } else {
                    Transition(s)
                }
            is EngineEvent.Ended ->
                if (s.status != PlaybackStatus.Playing && s.status != PlaybackStatus.Buffering) {
                    Transition(s)
                } else if (s.lastEndedAtMs != null && now - s.lastEndedAtMs < PlaybackPolicy.DOUBLE_ENDED_WINDOW_MS) {
                    Transition(s)
                } else {
                    trackEnded(s.copy(lastEndedAtMs = now), now)
                }
            is EngineEvent.Failed -> if (s.status in LIVE_STATUSES) recover(s, e.code, now) else Transition(s)
        }
    }

    private fun engineTime(
        s: MachineState,
        e: EngineEvent.Time,
    ): Transition {
        val dur = e.durationSeconds ?: s.durationSeconds
        var ns = s.copy(positionSeconds = e.positionSeconds, durationSeconds = dur, seekable = e.seekable)
        val retryAt = s.retryAtSeconds
        if (s.status == PlaybackStatus.Playing && s.trackRetries > 0 && retryAt != null &&
            e.positionSeconds - retryAt >= PlaybackPolicy.HEALTHY_PLAY_RESET_SECONDS
        ) {
            ns = ns.copy(trackRetries = 0, retryAtSeconds = null)
        }
        val effects = mutableListOf<PlaybackEffect>()
        val p = s.playback
        if (s.status == PlaybackStatus.Playing && dur != null && ns.preloadedPlayId != s.playId &&
            dur - e.positionSeconds <= PlaybackPolicy.PRELOAD_LEAD_SECONDS
        ) {
            val next = nextIndex(p.queue.size, p.currentIndex, p.shuffleOrder)
            if (next != null) {
                effects += PlaybackEffect.Preload(p.queue[next])
                ns = ns.copy(preloadedPlayId = s.playId)
            }
        }
        return Transition(ns, effects)
    }

    private fun enginePlaying(s: MachineState): Transition {
        if (s.status == PlaybackStatus.Paused && !s.wantsPlaying) {
            return Transition(s, listOf(PlaybackEffect.EnginePause))
        }
        if (s.status !in LIVE_STATUSES) return Transition(s)
        val record = s.recordedPlayId != s.playId
        val effects = buildList {
            add(PlaybackEffect.CancelTimer(TimerKind.LoadTimeout))
            add(PlaybackEffect.CancelTimer(TimerKind.BufferingGrace))
            add(PlaybackEffect.CancelTimer(TimerKind.StreamRetry))
            add(PlaybackEffect.CancelTimer(TimerKind.NetworkWait))
            if (record) {
                s.playback.currentTrack?.let { add(PlaybackEffect.RecordRecentPlay(it)) }
                add(PlaybackEffect.PersistSession)
            }
        }
        return Transition(
            s.copy(
                playback = s.playback.copy(status = PlaybackStatus.Playing, error = null),
                waiting = false,
                networkWait = null,
                linkRetries = 0,
                recordedPlayId = s.playId,
                interruption = null,
            ),
            effects,
        )
    }

    private fun engineWaiting(s: MachineState): Transition =
        when (s.status) {
            PlaybackStatus.Playing ->
                Transition(
                    s.copy(waiting = true),
                    listOf(PlaybackEffect.StartTimer(TimerKind.BufferingGrace, s.epoch, PlaybackPolicy.BUFFERING_GRACE_MS)),
                )
            PlaybackStatus.Loading, PlaybackStatus.Buffering -> Transition(s.copy(waiting = true))
            else -> Transition(s)
        }

    private fun recover(
        s: MachineState,
        code: PlayerErrorCode,
        now: Long,
    ): Transition {
        val dur = s.durationSeconds
        val networkLike = code == PlayerErrorCode.Network || code == PlayerErrorCode.Timeout
        if (networkLike && dur != null && s.positionSeconds > 0.0 &&
            dur - s.positionSeconds <= PlaybackPolicy.NEAR_END_SECONDS
        ) {
            return trackEnded(s.copy(lastEndedAtMs = now), now)
        }
        if (code == PlayerErrorCode.Unsupported || code == PlayerErrorCode.Blocked) return fail(s, code)
        if (networkLike && !s.online) {
            return Transition(
                s.copy(
                    playback = s.playback.copy(status = PlaybackStatus.Buffering),
                    networkWait = NetworkWait.Reload,
                    epoch = s.epoch,
                ),
                listOf(
                    PlaybackEffect.CancelTimer(TimerKind.LoadTimeout),
                    PlaybackEffect.StartTimer(TimerKind.NetworkWait, s.epoch, PlaybackPolicy.WAIT_ONLINE_MAX_MS),
                ),
            )
        }
        val trackRetries = s.trackRetries + 1
        if (trackRetries > PlaybackPolicy.STREAM_RETRY_PER_TRACK) return fail(s, code)
        val linkRetries = s.linkRetries + 1
        if (linkRetries > PlaybackPolicy.STREAM_RETRY_PER_LINK) {
            val avoid = s.playback.resolvedAudio?.avoidKey()?.let { setOf(it) } ?: emptySet()
            return reResolve(s.copy(trackRetries = trackRetries, retryAtSeconds = s.positionSeconds), s.positionSeconds, avoid, keepTrackRetries = true)
        }
        val shown = if (s.status == PlaybackStatus.Loading) PlaybackStatus.Loading else PlaybackStatus.Buffering
        return Transition(
            s.copy(
                playback = s.playback.copy(status = shown),
                linkRetries = linkRetries,
                trackRetries = trackRetries,
                retryAtSeconds = s.positionSeconds,
                waiting = false,
            ),
            listOf(
                PlaybackEffect.CancelTimer(TimerKind.LoadTimeout),
                PlaybackEffect.CancelTimer(TimerKind.BufferingGrace),
                PlaybackEffect.StartTimer(TimerKind.StreamRetry, s.epoch, PlaybackPolicy.streamRetryDelayMs(linkRetries)),
            ),
        )
    }

    private fun retryWithNewLink(s: MachineState): Transition =
        reResolve(s, s.positionSeconds, keepTrackRetries = true, keepLinkRetries = true)

    private fun trackEnded(
        s: MachineState,
        now: Long,
    ): Transition {
        val p = s.playback
        val idx = p.currentIndex
        if (idx == null || !isValidIndex(p.queue.size, idx)) return endQueue(s)
        if (s.stopAfterTrack) {
            return endQueue(s.copy(stopAfterTrack = false))
        }
        when {
            s.repeat == RepeatMode.One -> return startTrack(s, idx, 0.0, repeatingOnce = false)
            s.repeat == RepeatMode.Once && !s.repeatingOnce -> return startTrack(s, idx, 0.0, repeatingOnce = true)
        }
        val next = nextIndex(p.queue.size, idx, p.shuffleOrder)
        if (next != null) return startTrack(s, next, 0.0, repeatingOnce = false)
        if (restartQueueWhenFinished && p.queue.size > 1) {
            val first =
                if (isOrderUsable(p.shuffleOrder, p.queue.size, idx) && p.shuffleOrder != null) p.shuffleOrder.first() else 0
            return startTrack(s, first, 0.0, repeatingOnce = false)
        }
        return endQueue(s)
    }

    private fun endQueue(s: MachineState): Transition =
        Transition(
            s.copy(
                playback = s.playback.copy(status = PlaybackStatus.Ended),
                wantsPlaying = false,
                repeatingOnce = false,
                epoch = s.epoch + 1,
                engineLoaded = false,
                waiting = false,
                networkWait = null,
                positionSeconds = s.durationSeconds ?: s.positionSeconds,
            ),
            cancelAll() + PlaybackEffect.PersistSession,
        )

    private fun timer(
        s: MachineState,
        t: TimerFired,
        now: Long,
    ): Transition {
        if (t.token != s.epoch) return Transition(s)
        return when (t.kind) {
            TimerKind.ResolveRetry ->
                s.playback.currentTrack
                    ?.takeIf { s.status == PlaybackStatus.Resolving }
                    ?.let { Transition(s, listOf(PlaybackEffect.Resolve(s.epoch, it, s.avoid))) }
                    ?: Transition(s)
            TimerKind.LoadTimeout ->
                if (s.status == PlaybackStatus.Loading) recover(s, PlayerErrorCode.Timeout, now) else Transition(s)
            TimerKind.BufferingGrace ->
                if (s.status == PlaybackStatus.Playing && s.waiting) {
                    Transition(s.copy(playback = s.playback.copy(status = PlaybackStatus.Buffering)))
                } else {
                    Transition(s)
                }
            TimerKind.StreamRetry ->
                if (s.status == PlaybackStatus.Loading || s.status == PlaybackStatus.Buffering) retryWithNewLink(s) else Transition(s)
            TimerKind.NetworkWait ->
                if (s.networkWait != null) fail(s, PlayerErrorCode.Network) else Transition(s)
        }
    }

    private fun system(
        s: MachineState,
        e: SystemEvent,
        now: Long,
    ): Transition =
        when (e) {
            is SystemEvent.AudioFocusLost -> {
                if (s.status in PAUSABLE_STATUSES) {
                    val t = pause(s, now)
                    Transition(t.state.copy(interruption = Interruption(resumeWanted = true, atMs = now)), t.effects)
                } else {
                    Transition(s)
                }
            }
            SystemEvent.AudioFocusGained -> {
                val i = s.interruption
                when {
                    i == null -> Transition(s)
                    i.resumeWanted && s.status == PlaybackStatus.Paused &&
                        now - i.atMs <= PlaybackPolicy.INTERRUPTION_GIVE_UP_MS -> resumePaused(s.copy(interruption = null), now)
                    else -> Transition(s.copy(interruption = null))
                }
            }
            SystemEvent.BecameNoisy -> if (s.status in PAUSABLE_STATUSES) pause(s, now) else Transition(s)
            is SystemEvent.NetworkChanged -> network(s.copy(online = e.online), e.online)
            SystemEvent.AppBackgrounded -> Transition(s.copy(foreground = false), listOf(PlaybackEffect.PersistSession))
            SystemEvent.AppForegrounded -> Transition(s.copy(foreground = true))
        }

    private fun network(
        s: MachineState,
        online: Boolean,
    ): Transition {
        if (!online || s.networkWait == null) return Transition(s)
        val cancel = PlaybackEffect.CancelTimer(TimerKind.NetworkWait)
        val t =
            when (s.networkWait) {
                NetworkWait.Resolve ->
                    Transition(
                        s.copy(networkWait = null),
                        listOfNotNull(s.playback.currentTrack?.let { PlaybackEffect.Resolve(s.epoch, it, s.avoid) }),
                    )
                NetworkWait.Reload -> retryWithNewLink(s)
            }
        return Transition(t.state, listOf(cancel) + t.effects)
    }

    private companion object {
        val TERMINAL_CODES = setOf(PlayerErrorCode.NoAudio, PlayerErrorCode.ClipOnly)

        val LIVE_STATUSES = setOf(PlaybackStatus.Loading, PlaybackStatus.Playing, PlaybackStatus.Buffering)

        val PAUSABLE_STATUSES = LIVE_STATUSES + PlaybackStatus.Resolving
    }
}
