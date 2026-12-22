package id.my.aurely.shared.domain.player.engine

import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.player.EngineEvent
import id.my.aurely.shared.domain.player.MachineState
import id.my.aurely.shared.domain.player.PlaybackCoordinator
import id.my.aurely.shared.domain.player.PlaybackEffect
import id.my.aurely.shared.domain.player.PlaybackEffectRunner
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.RepeatMode
import id.my.aurely.shared.domain.player.ResolverEvent
import id.my.aurely.shared.domain.player.TimerFired
import id.my.aurely.shared.domain.player.TimerKind
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.player.isValidIndex
import id.my.aurely.shared.domain.player.nextIndex
import id.my.aurely.shared.domain.player.proxy.PlaybackBandwidthMeter
import id.my.aurely.shared.domain.player.toPrefs
import id.my.aurely.shared.domain.repository.PlayerSessionRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.playerui.fadeLengthS
import id.my.aurely.shared.playerui.shouldStartSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import id.my.aurely.shared.playerui.CROSSFADE_MIN_REMAINING_S
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CoroutinePlaybackEffectRunner(
    private val scope: CoroutineScope,
    private val engine: PlaybackEngine,
    private val resolver: AudioSourceResolver,
    private val sessions: PlayerSessionRepository,
    private val recorder: RecentPlayRecorder,
    private val clock: Clock,
    private val crossfadeAllowed: () -> Boolean = { true },
    private val gaplessOverlap: Boolean = true,
    private val warmNextAfterMs: Long = 0L,
) : PlaybackEffectRunner {
    private var dispatchFn: ((PlayerEvent) -> Unit)? = null
    private var stateFn: (() -> MachineState)? = null

    private val timers = mutableMapOf<TimerKind, Job>()
    private var resolveJob: Job? = null
    private var tickerJob: Job? = null

    private val storeLock = Mutex()

    private class Cached(
        val audio: ResolvedAudio,
        val atMs: Long,
    )

    private var loaded: Pair<String, ResolvedAudio>? = null
    private val history = LinkedHashMap<String, Cached>()

    private class Preloaded(
        val trackId: String,
        val audio: ResolvedAudio,
        val atMs: Long,
    )

    private var preloaded: Preloaded? = null
    private var preloadJob: Job? = null
    private var preloadingTrackId: String? = null

    private var warmJob: Job? = null

    private var switchedPlayId: Long = -1

    fun bind(coordinator: PlaybackCoordinator) {
        dispatchFn = coordinator::dispatch
        stateFn = { coordinator.state }
        engine.sink =
            EngineEventSink { event ->
                coordinator.dispatch(event)
                if (event is EngineEvent.Time) maybeStartSwitch(event)
            }
    }

    fun start() {
        if (tickerJob != null) return
        tickerJob =
            scope.launch {
                while (true) {
                    delay(POSITION_SAVE_MS)
                    val s = stateFn?.invoke() ?: continue
                    if (s.status == PlaybackStatus.Playing && s.engineLoaded) savePosition(s)
                }
            }
    }

    fun close() {
        tickerJob?.cancel()
        tickerJob = null
        resolveJob?.cancel()
        resolveJob = null
        dropPreload()
        warmJob?.cancel()
        warmJob = null
        timers.values.forEach { it.cancel() }
        timers.clear()
    }

    override fun run(
        effect: PlaybackEffect,
        state: MachineState,
    ) {
        when (effect) {
            is PlaybackEffect.Resolve -> resolve(effect, state)
            is PlaybackEffect.Load -> {
                remember(state, effect.audio)
                engine.load(effect.loadId, effect.audio, effect.startAtSeconds, effect.autoplay, cacheKeyFor(state, effect.audio))
                preloaded = null
                warmNext()
            }
            PlaybackEffect.EnginePlay -> engine.play()
            PlaybackEffect.EnginePause -> engine.pause()
            PlaybackEffect.EngineStop -> engine.stop()
            is PlaybackEffect.EngineSeek -> engine.seekTo(effect.seconds)
            is PlaybackEffect.StartTimer -> startTimer(effect)
            is PlaybackEffect.CancelTimer -> timers.remove(effect.kind)?.cancel()
            is PlaybackEffect.Preload -> preload(effect.track)
            is PlaybackEffect.RecordRecentPlay -> {
                val track = effect.track
                scope.launch { guarded { recorder.record(track) } }
            }
            PlaybackEffect.PersistSession -> persist(state)
            PlaybackEffect.ClearSession -> {
                dropPreload()
                warmJob?.cancel()
                loaded = null
                history.clear()
                scope.launch { storeLock.withLock { guarded { sessions.clear() } } }
            }
        }
    }

    private fun cacheKeyFor(
        s: MachineState,
        audio: ResolvedAudio,
    ): String? = s.playback.currentTrack?.let { cacheKeyOf(it, audio) }

    private fun cacheKeyOf(
        track: Track,
        audio: ResolvedAudio,
    ): String =
        "${track.id.value}|${audio.source?.value.orEmpty()}|${audio.handoff?.videoId.orEmpty()}|${songOf(track)}" +
            "|${audio.formatMime.orEmpty()}|${audio.bitrate}"

    private fun songOf(track: Track): String = "${track.title}|${track.artistText}".lowercase()

    private fun keyOf(track: Track): String = "${track.id.value}|${songOf(track)}"

    private fun warmNext() {
        warmJob?.cancel()
        if (warmNextAfterMs <= 0L) return
        warmJob =
            scope.launch {
                delay(warmNextAfterMs)
                if (PlaybackBandwidthMeter.isCautious()) return@launch
                val s = stateFn?.invoke() ?: return@launch
                if (s.status != PlaybackStatus.Playing || s.repeat == RepeatMode.One) return@launch
                val p = s.playback
                val next = nextIndex(p.queue.size, p.currentIndex, p.shuffleOrder) ?: return@launch
                val track = p.queue[next]
                val key = keyOf(track)
                if (preloaded?.trackId == key || preloadingTrackId == key) return@launch
                val audio =
                    takeFromHistory(key) ?: try {
                        (resolver.resolve(track, emptySet()) as? AudioResolution.Resolved)?.audio
                    } catch (c: CancellationException) {
                        throw c
                    } catch (ignored: Exception) {
                        null
                    } ?: return@launch
                history[key] = Cached(audio, clock.nowMs())
                while (history.size > HISTORY_MAX) history.remove(history.keys.first())
                engine.warmNext(audio, cacheKeyOf(track, audio))
            }
    }

    private fun preload(track: Track) {
        if (!engine.supportsCrossfade || !crossfadeAllowed()) return
        val id = keyOf(track)
        if (preloaded?.trackId == id || preloadingTrackId == id) return
        dropPreload()
        preloadingTrackId = id
        preloadJob =
            scope.launch {
                val audio =
                    takeFromHistory(id) ?: try {
                        (resolver.resolve(track, emptySet()) as? AudioResolution.Resolved)?.audio
                    } catch (c: CancellationException) {
                        throw c
                    } catch (ignored: Exception) {
                        null
                    }
                if (preloadingTrackId != id) return@launch
                preloadingTrackId = null
                if (audio != null) {
                    preloaded = Preloaded(id, audio, clock.nowMs())
                    engine.preloadNext(audio, cacheKeyOf(track, audio))
                }
            }
    }

    suspend fun prepareFor(track: Track, timeoutMs: Long): Boolean {
        preload(track)
        val job = preloadJob
        withTimeoutOrNull(timeoutMs) { job?.join() }
        return preloaded?.trackId == keyOf(track)
    }

    fun isPrepared(track: Track): Boolean {
        val p = preloaded ?: return false
        return p.trackId == keyOf(track) && clock.nowMs() - p.atMs <= PRELOAD_TTL_MS
    }

    private fun dropPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadingTrackId = null
        preloaded = null
    }

    private fun takePreloaded(trackId: String): ResolvedAudio? {
        val p = preloaded ?: return null
        if (p.trackId != trackId) return null
        preloaded = null
        return if (clock.nowMs() - p.atMs <= PRELOAD_TTL_MS) p.audio else null
    }

    private fun maybeStartSwitch(e: EngineEvent.Time) {
        if (!engine.supportsCrossfade || !crossfadeAllowed()) return
        val ready = preloaded ?: return
        if (e.loadId != engine.activeLoadId) return
        val s = stateFn?.invoke() ?: return
        if (s.status != PlaybackStatus.Playing || !s.engineLoaded) return
        if (s.stopAfterTrack || s.repeat == RepeatMode.One) return
        if (s.repeat == RepeatMode.Once && !s.repeatingOnce) return
        if (switchedPlayId == s.playId) return
        val duration = e.durationSeconds ?: return
        val p = s.playback
        val next = nextIndex(p.queue.size, p.currentIndex, p.shuffleOrder) ?: return
        if (keyOf(p.queue[next]) != ready.trackId) return
        val setting = if (s.crossfadeSeconds > 0) s.crossfadeSeconds else if (gaplessOverlap) 0 else return
        val remaining = duration - e.positionSeconds
        val plan = if (s.crossfadeSeconds > 0) engine.autoPlan() else null
        val length =
            if (plan != null) {
                if (remaining > duration - plan.startS || remaining <= CROSSFADE_MIN_REMAINING_S) return
                minOf(plan.lengthS, remaining)
            } else {
                if (!shouldStartSwitch(remaining, setting, duration)) return
                fadeLengthS(setting, duration)
            }
        switchedPlayId = s.playId
        engine.armCrossfade((length * 1000.0).toLong())
        plan?.let { engine.armCurve(it.curve) }
        dispatchFn?.invoke(UserAction.Next)
    }

    private fun startTimer(e: PlaybackEffect.StartTimer) {
        timers[e.kind]?.cancel()
        timers[e.kind] =
            scope.launch {
                delay(e.delayMs)
                dispatchFn?.invoke(TimerFired(e.kind, e.token))
            }
    }

    private fun resolve(
        e: PlaybackEffect.Resolve,
        s: MachineState,
    ) {
        resolveJob?.cancel()
        resolveJob = null
        val fresh =
            s.resolveFailures == 0 &&
                s.linkRetries == 0 &&
                s.trackRetries == 0 &&
                s.mismatchRetries == 0 &&
                e.avoid.isEmpty()
        if (fresh) {
            val ahead = takePreloaded(keyOf(e.track))
            if (ahead != null) {
                dispatchFn?.invoke(ResolverEvent.Resolved(e.requestId, ahead))
                return
            }
            val hit = takeFromHistory(keyOf(e.track))
            if (hit != null) {
                dispatchFn?.invoke(ResolverEvent.Resolved(e.requestId, hit))
                return
            }
        }
        val inFlight = preloadingTrackId
        if (inFlight != null && inFlight != keyOf(e.track)) dropPreload()
        resolveJob =
            scope.launch {
                val event =
                    try {
                        when (val r = resolver.resolve(e.track, e.avoid)) {
                            is AudioResolution.Resolved -> ResolverEvent.Resolved(e.requestId, r.audio)
                            is AudioResolution.Rejected -> ResolverEvent.Rejected(e.requestId, r.source, r.code)
                            is AudioResolution.Failed -> ResolverEvent.Failed(e.requestId, r.code)
                        }
                    } catch (c: CancellationException) {
                        throw c
                    } catch (ignored: Exception) {
                        ResolverEvent.Failed(e.requestId, PlayerErrorCode.ResolveFailed)
                    }
                dispatchFn?.invoke(event)
            }
    }

    private fun remember(
        s: MachineState,
        audio: ResolvedAudio,
    ) {
        val id = s.playback.currentTrack?.let { keyOf(it) } ?: return
        val prev = loaded
        if (prev != null && prev.first != id) {
            history.remove(prev.first)
            history[prev.first] = Cached(prev.second, clock.nowMs())
            while (history.size > HISTORY_MAX) history.remove(history.keys.first())
        }
        loaded = id to audio
    }

    private fun takeFromHistory(trackId: String): ResolvedAudio? {
        val c = history.remove(trackId) ?: return null
        return if (clock.nowMs() - c.atMs <= PREVIOUS_CACHE_MS) c.audio else null
    }

    private fun persist(s: MachineState) {
        val pb = s.playback
        val prefs = s.toPrefs()
        val queue = pb.queue
        val index = pb.currentIndex
        val order = pb.shuffleOrder
        val trackId = pb.currentTrack?.id?.value
        val pos = positionToSave(s)
        scope.launch {
            storeLock.withLock {
                guarded { sessions.setPrefs(prefs) }
                if (index != null && queue.isNotEmpty() && isValidIndex(queue.size, index)) {
                    guarded { sessions.save(queue, index, order) }
                    if (trackId != null) guarded { sessions.savePosition(trackId, pos) }
                }
            }
        }
    }

    private fun savePosition(s: MachineState) {
        val trackId = s.playback.currentTrack?.id?.value ?: return
        val pos = positionToSave(s)
        scope.launch { storeLock.withLock { guarded { sessions.savePosition(trackId, pos) } } }
    }

    private fun positionToSave(s: MachineState): Double = if (s.engineLoaded) s.positionSeconds else s.startAtSeconds

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (c: CancellationException) {
            throw c
        } catch (ignored: Exception) {
        }
    }

    companion object {
        const val POSITION_SAVE_MS: Long = 5_000L

        const val PREVIOUS_CACHE_MS: Long = 20 * 60_000L

        const val HISTORY_MAX: Int = 20

        const val PRELOAD_TTL_MS: Long = 5 * 60_000L
    }
}
