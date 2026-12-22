@file:OptIn(UnstableApi::class)

package id.my.aurely.shared.domain.player.engine

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import id.my.aurely.shared.domain.player.proxy.PlaybackBandwidthMeter
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.player.EngineEvent
import id.my.aurely.shared.crossmix.CrossmixAnalysis
import id.my.aurely.shared.crossmix.CrossmixPlanner
import id.my.aurely.shared.crossmix.FadeCurve
import id.my.aurely.shared.crossmix.TrackAnalysis
import id.my.aurely.shared.crossmix.TransitionPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class Media3PlaybackEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val monotonicMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val proxyUrlFor: ((ResolvedAudio) -> String?)? = null,
    private val onSourceRejected: ((ResolvedAudio) -> Unit)? = null,
    private val keepCacheOnEnd: () -> Boolean = { false },
) : PlaybackEngine {
    private val appContext = context.applicationContext

    override var sink: EngineEventSink? = null

    override var activeLoadId: Long? = null
        private set

    override val audioSessionId: Int?
        get() =
            if (activeLoadId == null) {
                null
            } else {
                player?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET }
            }

    private var player: ExoPlayer? = null
    private var tickerJob: Job? = null
    private val stall = StallLadder()
    private val progress = ProgressWatchdog()

    private var patienceRounds = 0

    private val pendingPurge = HashMap<String, Job>()

    private var activeAudio: ResolvedAudio? = null
    private var activeCacheKey: String? = null
    private var usingProxy = false
    private var lastPositionMs = 0L
    private var tickCount = 0

    private var nextPlayer: ExoPlayer? = null
    private var nextKey: String? = null

    private var outgoing: ExoPlayer? = null

    private var armedFadeMs = 0L
    private var armedUntilMs = 0L
    private var fadeActive = false
    private var fadeStartMs = 0L
    private var fadeLenMs = 1L
    private var fadeJob: Job? = null
    private val listeners = HashMap<ExoPlayer, SlotListener>()

    private var selfPausePending = false

    override fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String?,
    ) {
        cancelWarm()
        if (!cacheKey.isNullOrEmpty() && cacheKey == nextKey && nextPlayer != null && autoplay && startAtSeconds <= 0.0) {
            adoptNext(loadId, audio, cacheKey)
            return
        }
        discardNext()
        cancelFade()
        releaseOutgoing()
        transportArmed = false
        resetTransport()
        val p = ensurePlayer()
        if (p.playWhenReady && !autoplay) selfPausePending = true
        val previousKey = activeCacheKey
        if (!cacheKey.isNullOrEmpty()) cancelPurge(cacheKey)
        if (!previousKey.isNullOrEmpty() && previousKey != cacheKey) schedulePurge(previousKey)
        activeLoadId = loadId
        activeAudio = audio
        PlaybackAudioDiagnostics.clear()
        activeCacheKey = cacheKey
        usingProxy = false
        stall.reset()
        progress.reset()
        tickCount = 0
        val startMs = secondsToMs(startAtSeconds)
        lastPositionMs = startMs
        p.setMediaSource(mediaSourceFor(urlFor(audio), audio, cacheKey), startMs)
        p.playWhenReady = autoplay
        p.prepare()
        startTicker()
    }

    private var transportGain = 1f
    private var transportJob: Job? = null
    private var transportArmed = false

    fun armTransportFade() {
        transportArmed = true
    }

    private fun resetTransport() {
        transportJob?.cancel()
        transportJob = null
        transportGain = 1f
    }

    private fun rampTransport(to: Float, onDone: () -> Unit = {}) {
        transportJob?.cancel()
        val from = transportGain
        val start = monotonicMs()
        val length = (TRANSPORT_FADE_MS * kotlin.math.abs(to - from)).toLong().coerceAtLeast(1L)
        transportJob =
            scope.launch {
                do {
                    delay(FADE_STEP_MS)
                    val t = ((monotonicMs() - start).toFloat() / length).coerceIn(0f, 1f)
                    transportGain = from + (to - from) * t
                    applyVolumes()
                } while (t < 1f)
                onDone()
            }
    }

    override fun play() {
        val p = player ?: return
        val fade = transportArmed
        transportArmed = false
        if (fade) {
            if (!p.playWhenReady) transportGain = 0f
            applyVolumes()
            rampTransport(1f)
        } else {
            resetTransport()
            applyVolumes()
        }
        when (p.playbackState) {
            Player.STATE_IDLE -> p.prepare()
            Player.STATE_ENDED -> p.seekToDefaultPosition()
            else -> Unit
        }
        val stillPlaying = p.isPlaying
        p.play()
        if (stillPlaying) emit { EngineEvent.Playing(it) }
    }

    override fun pause() {
        val p = player ?: return
        val fade = transportArmed
        transportArmed = false
        val doPause = {
            if (p.playWhenReady) selfPausePending = true
            p.pause()
        }
        if (fade && p.isPlaying) {
            rampTransport(0f, doPause)
        } else {
            transportJob?.cancel()
            doPause()
        }
    }

    override fun seekTo(seconds: Double) {
        player?.seekTo(secondsToMs(seconds))
    }

    override fun stop() {
        transportArmed = false
        resetTransport()
        stopTicker()
        activeCacheKey?.takeIf { it.isNotEmpty() }?.let { schedulePurge(it) }
        activeLoadId = null
        activeAudio = null
        activeCacheKey = null
        usingProxy = false
        stall.reset()
        progress.reset()
        val p = player ?: return
        val fadeMs = takeArmedFadeMs()
        if (fadeMs != null && nextPlayer != null && p.isPlaying) {
            cancelFade()
            releaseOutgoing()
            outgoing = p
            player = null
            startFade(fadeMs)
            return
        }
        if (p.playWhenReady) selfPausePending = true
        p.stop()
        p.clearMediaItems()
    }

    override fun setVolume(fraction: Float) {
        volume = fraction.coerceIn(0f, 1f)
        applyVolumes()
    }

    override fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.5f, 2f)
        this.speed = s
        val params = PlaybackParameters(s, 1f)
        player?.playbackParameters = params
        nextPlayer?.playbackParameters = params
        outgoing?.playbackParameters = params
    }

    override fun setSkipSilence(enabled: Boolean) {
        skipSilence = enabled
        player?.skipSilenceEnabled = enabled
        nextPlayer?.skipSilenceEnabled = enabled
        outgoing?.skipSilenceEnabled = enabled
    }

    override fun release() {
        stopTicker()
        cancelFade()
        activeLoadId = null
        activeAudio = null
        sink = null
        cancelWarm()
        discardNext()
        releaseOutgoing()
        player?.let { destroy(it) }
        player = null
    }

    override val supportsCrossfade: Boolean get() = true

    private var warmJob: Job? = null
    private var warmWriter: CacheWriter? = null

    override fun warmNext(
        audio: ResolvedAudio,
        cacheKey: String,
    ) {
        cancelWarm()
        val url = urlFor(audio)
        if (url != audio.handoff?.directUrl) return
        mediaSourceFor(url, audio, cacheKey)
        val cached = factories?.cached ?: return
        cancelPurge(cacheKey)
        val writer =
            CacheWriter(
                cached.createDataSource() as CacheDataSource,
                DataSpec
                    .Builder()
                    .setUri(url)
                    .setKey(cacheKey)
                    .setLength(WARM_BYTES)
                    .build(),
                null,
                null,
            )
        warmWriter = writer
        warmJob =
            scope.launch {
                withContext(Dispatchers.IO) {
                    try {
                        writer.cache()
                    } catch (ignored: Exception) {
                    }
                }
            }
    }

    private fun cancelWarm() {
        warmWriter?.cancel()
        warmWriter = null
        warmJob?.cancel()
        warmJob = null
    }

    override fun preloadNext(
        audio: ResolvedAudio,
        cacheKey: String?,
    ) {
        if (activeLoadId == null || cacheKey.isNullOrEmpty()) return
        discardNext()
        val b = buildPlayer()
        b.playWhenReady = false
        b.volume = 0f
        b.setMediaSource(mediaSourceFor(urlFor(audio), audio, cacheKey), 0L)
        b.prepare()
        nextPlayer = b
        nextKey = cacheKey
    }

    private val analysisDispatcher by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(
                {
                    runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                    r.run()
                },
                "mv-crossmix-analysis",
            ).apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    private val analyses = HashMap<String, TrackAnalysis>()
    private var analysisJob: Job? = null
    private var analysisAfterMs = 0L
    private var armedCurve = FadeCurve.EqualPower
    private var fadeCurve = FadeCurve.EqualPower

    override fun autoPlan(): TransitionPlan? {
        val current = analyses[activeCacheKey] ?: return null
        return CrossmixPlanner.plan(current, analyses[nextKey])
    }

    override fun armCurve(curve: FadeCurve) {
        armedCurve = curve
    }

    private fun analyzeIfNeeded() {
        if (analysisJob?.isActive == true || monotonicMs() < analysisAfterMs) return
        analysisAfterMs = monotonicMs() + 10_000L
        if (deviceIsHot()) return
        val keys = listOfNotNull(activeCacheKey, nextKey).filter { it.isNotEmpty() && it !in analyses }
        if (keys.isEmpty()) return
        val cache = diskCache(appContext) ?: return
        analysisJob =
            scope.launch {
                for (key in keys) {
                    val result =
                        withContext(analysisDispatcher) {
                            EnvelopeReader.read(cache, key)?.let { CrossmixAnalysis.analyze(it, EnvelopeReader.HOP_S) }
                        }
                    if (result != null) analyses[key] = result
                }
            }
    }

    private fun deviceIsHot(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return false
        return runCatching { pm.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE }.getOrDefault(false)
    }

    override fun armCrossfade(durationMs: Long) {
        armedCurve = FadeCurve.EqualPower
        armedFadeMs = durationMs.coerceAtLeast(1L)
        armedUntilMs = monotonicMs() + ARM_WINDOW_MS
    }

    private fun takeArmedFadeMs(): Long? {
        val ok = armedUntilMs > 0L && monotonicMs() <= armedUntilMs
        armedUntilMs = 0L
        return if (ok) armedFadeMs else null
    }

    private fun adoptNext(
        loadId: Long,
        audio: ResolvedAudio,
        cacheKey: String,
    ) {
        val b = nextPlayer ?: return
        nextPlayer = null
        nextKey = null
        player?.let { destroy(it) }
        player = b
        val previousKey = activeCacheKey
        cancelPurge(cacheKey)
        if (!previousKey.isNullOrEmpty() && previousKey != cacheKey) schedulePurge(previousKey)
        activeLoadId = loadId
        activeAudio = audio
        activeCacheKey = cacheKey
        usingProxy = false
        stall.reset()
        progress.reset()
        tickCount = 0
        lastPositionMs = 0L
        applyVolumes()
        b.playWhenReady = true
        if (b.playbackState == Player.STATE_BUFFERING) emit { EngineEvent.Waiting(it) }
        startTicker()
    }

    private fun discardNext() {
        nextPlayer?.let { destroy(it) }
        nextPlayer = null
        nextKey = null
    }

    private fun releaseOutgoing() {
        outgoing?.let { destroy(it) }
        outgoing = null
    }

    private fun destroy(p: ExoPlayer) {
        filters.remove(p)
        listeners.remove(p)?.let { p.removeListener(it) }
        p.stop()
        p.release()
    }

    private fun fadeT(): Double = ((monotonicMs() - fadeStartMs).toDouble() / fadeLenMs).coerceIn(0.0, 1.0)

    private fun startFade(durationMs: Long) {
        fadeActive = true
        fadeCurve = armedCurve
        armedCurve = FadeCurve.EqualPower
        fadeStartMs = monotonicMs()
        fadeLenMs = durationMs.coerceAtLeast(1L)
        applyVolumes()
        fadeJob?.cancel()
        fadeJob =
            scope.launch {
                while (true) {
                    delay(FADE_STEP_MS)
                    applyVolumes()
                    if (fadeT() >= 1.0) break
                }
                cancelFade()
                releaseOutgoing()
            }
    }

    private fun cancelFade() {
        fadeJob?.cancel()
        fadeJob = null
        fadeActive = false
        applyVolumes()
    }

    private fun applyVolumes() {
        val (outGain, inGain) = if (fadeActive) CrossmixPlanner.gains(fadeCurve, fadeT()) else 1.0 to 1.0
        val silk = fadeActive && fadeCurve == FadeCurve.SilkBlend
        player?.let { filters[it]?.highPassHz = if (silk) CrossmixPlanner.silkHighPassHz(fadeT()).toFloat() else 0f }
        player?.let { filters[it]?.lowPassHz = 0f }
        outgoing?.let { filters[it]?.lowPassHz = if (silk) CrossmixPlanner.silkLowPassHz(fadeT()).toFloat() else 0f }
        outgoing?.let { filters[it]?.highPassHz = 0f }
        player?.volume = (volume * inGain).toFloat() * transportGain
        outgoing?.volume = (volume * outGain).toFloat() * transportGain
        nextPlayer?.volume = 0f
    }

    private var volume = 1f
    private var speed = 1f
    private var skipSilence = false

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        return buildPlayer().also {
            player = it
            applyVolumes()
        }
    }

    private val filters = HashMap<ExoPlayer, TransitionFilter>()

    private fun renderersWith(filter: TransitionFilter) =
        object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink =
                DefaultAudioSink
                    .Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(filter))
                    .build()
        }

    private fun buildPlayer(): ExoPlayer {
        val filter = TransitionFilter()
        val sharedSession =
            (player ?: outgoing ?: nextPlayer)?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET }
        val loadControl =
            DefaultLoadControl
                .Builder()
                .apply {
                    if (PlaybackBandwidthMeter.isCautious()) {
                        setBufferDurationsMs(240_000, 600_000, 4_000, 12_000)
                    } else {
                        setBufferDurationsMs(20_000, 90_000, 1_500, 4_000)
                        setTargetBufferBytes(8 * 1024 * 1024)
                    }
                }
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        val p =
            ExoPlayer
                .Builder(appContext, renderersWith(filter))
                .setLoadControl(loadControl)
                .setAudioAttributes(AUDIO_ATTRS, false)
                .setHandleAudioBecomingNoisy(false)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .experimentalSetDynamicSchedulingEnabled(true)
                .build()
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        p.trackSelectionParameters =
            p.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
        if (sharedSession != null) p.audioSessionId = sharedSession
        p.playbackParameters = PlaybackParameters(speed, 1f)
        p.skipSilenceEnabled = skipSilence
        val l = SlotListener(p)
        listeners[p] = l
        filters[p] = filter
        p.addListener(l)
        return p
    }

    private inner class SlotListener(
        private val owner: ExoPlayer,
    ) : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            if (owner !== player) return
            val selected = tracks.groups.firstNotNullOfOrNull { group ->
                if (group.type != C.TRACK_TYPE_AUDIO) return@firstNotNullOfOrNull null
                (0 until group.length).firstNotNullOfOrNull { index ->
                    if (!group.isTrackSelected(index)) return@firstNotNullOfOrNull null
                    group.getTrackFormat(index)
                }
            }
            if (selected == null) {
                PlaybackAudioDiagnostics.clear()
            } else {
                PlaybackAudioDiagnostics.update(
                    PlaybackAudioFormat(
                        sampleMimeType = selected.sampleMimeType,
                        codecs = selected.codecs,
                        sampleRateHz = selected.sampleRate,
                        channelCount = selected.channelCount,
                        pcmEncoding = selected.pcmEncoding,
                    ),
                )
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (owner !== player) return
            val p = player ?: return
            when (state) {
                Player.STATE_BUFFERING -> if (p.playWhenReady) emit { EngineEvent.Waiting(it) }
                Player.STATE_ENDED -> {
                    val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                    val pos = maxOf(0L, p.currentPosition)
                    val estimated = activeAudio?.formatMime?.contains("mpeg", ignoreCase = true) == true
                    if (!estimated && dur != null && dur - pos > PREMATURE_END_MS) {
                        activeCacheKey?.takeIf { it.isNotEmpty() }?.let { removeFromCache(it) }
                        emit { EngineEvent.Failed(it, PlayerErrorCode.Network) }
                    } else {
                        purgeFinishedFromCache()
                        emit { EngineEvent.Ended(it) }
                    }
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (owner !== player) return
            if (isPlaying) emit { EngineEvent.Playing(it) }
        }

        override fun onPlayWhenReadyChanged(
            playWhenReady: Boolean,
            reason: Int,
        ) {
            if (owner !== player) return
            if (playWhenReady) return
            if (selfPausePending) {
                selfPausePending = false
                return
            }
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE
            ) {
                emit { EngineEvent.Paused(it) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (owner === nextPlayer) {
                nextKey = null
                return
            }
            if (owner !== player) return
            val httpStatus = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            val offlineLike =
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            val chunkSuspect = !offlineLike && (httpStatus == null || !EngineLogic.isUrlRejectedStatus(httpStatus))
            if (!chunkingOff && !usingProxy && chunkSuspect && activeAudio?.handoff?.directUrl != null) {
                chunkingOff = true
                factories = null
                reopen()
                return
            }
            val status = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            if (status != null && EngineLogic.isUrlRejectedStatus(status)) {
                activeAudio?.let { onSourceRejected?.invoke(it) }
            }
            if (!offlineLike) activeCacheKey?.takeIf { it.isNotEmpty() }?.let { removeFromCache(it) }
            if (switchToProxy()) return
            emit { EngineEvent.Failed(it, EngineLogic.mapErrorCode(error.errorCode)) }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob =
            scope.launch {
                while (true) {
                    delay(TICK_MS)
                    tick()
                }
            }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun tick() {
        val p = player ?: return
        if (activeLoadId == null) return
        analyzeIfNeeded()
        val state = p.playbackState
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val pos = maxOf(0L, p.currentPosition)
        val buffering = state == Player.STATE_BUFFERING && p.playWhenReady
        val now = monotonicMs()
        var action = stall.onTick(now, buffering, pos, dur)
        if (action == StallAction.None) {
            val wantsPlay = p.playWhenReady && (state == Player.STATE_READY || state == Player.STATE_BUFFERING || state == Player.STATE_IDLE)
            action = progress.onTick(now, wantsPlay, pos, dur)
            if (action != StallAction.None) stall.reset()
        } else {
            progress.reset()
        }
        when (action) {
            StallAction.None -> Unit
            StallAction.Reopen -> reopen(keepCache = networkTrouble())
            StallAction.ProxyOrReopen -> if (!switchToProxy()) reopen(keepCache = networkTrouble())
            StallAction.FailNetwork -> {
                if (networkTrouble() && ++patienceRounds <= MAX_PATIENCE_ROUNDS) {
                    reopen(keepCache = true)
                } else {
                    activeCacheKey?.takeIf { it.isNotEmpty() }?.let { removeFromCache(it) }
                    emit { EngineEvent.Failed(it, PlayerErrorCode.Network) }
                }
            }
            StallAction.Ended -> {
                purgeFinishedFromCache()
                emit { EngineEvent.Ended(it) }
            }
        }
        if (state == Player.STATE_READY || state == Player.STATE_BUFFERING) {
            if (p.isPlaying) {
                patienceRounds = 0
                lastPositionMs = pos
                emitTime(p, pos, dur)
            } else if (++tickCount % 4 == 0) {
                emitTime(p, pos, dur)
            }
        }
    }

    fun livePositionSeconds(): Double? {
        val p = player ?: return null
        if (activeLoadId == null) return null
        return maxOf(0L, p.currentPosition) / 1000.0
    }

    private fun emitTime(
        p: ExoPlayer,
        posMs: Long,
        durMs: Long?,
    ) = emit { EngineEvent.Time(it, posMs / 1000.0, durMs?.let { d -> d / 1000.0 }, p.isCurrentMediaItemSeekable) }

    private fun purgeFinishedFromCache() {
        if (keepCacheOnEnd()) return
        val key = activeCacheKey?.takeIf { it.isNotEmpty() } ?: return
        cancelPurge(key)
        removeFromCache(key)
    }

    private fun schedulePurge(key: String) {
        cancelPurge(key)
        pendingPurge[key] =
            scope.launch {
                delay(PURGE_DELAY_MS)
                pendingPurge.remove(key)
                if (key == activeCacheKey || key == nextKey) return@launch
                removeFromCache(key)
            }
    }

    private fun cancelPurge(key: String) {
        pendingPurge.remove(key)?.cancel()
    }

    private fun removeFromCache(key: String) {
        val cache = diskCache(appContext) ?: return
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    cache.removeResource(key)
                    cache.removeResource(proxyKey(key))
                } catch (e: Exception) {
                }
            }
        }
    }

    private fun reopen(keepCache: Boolean = false) {
        val p = player ?: return
        val audio = activeAudio ?: return
        val pos = EngineLogic.resumePositionMs(p.currentPosition, lastPositionMs)
        val url = if (usingProxy) proxyUrlFor?.invoke(audio) ?: urlFor(audio) else urlFor(audio)
        if (keepCache) {
            val key = activeCacheKey?.takeIf { it.isNotEmpty() }
            p.setMediaSource(mediaSourceFor(url, audio, key), pos)
            p.prepare()
            return
        }
        activeCacheKey?.takeIf { it.isNotEmpty() }?.let { removeFromCache(it) }
        p.setMediaSource(mediaSourceFor(url, audio, null), pos)
        p.prepare()
    }

    private fun networkTrouble(): Boolean = PlaybackBandwidthMeter.estimateBps()?.let { it < PlaybackBandwidthMeter.CAUTIOUS_BPS } ?: true

    private fun proxyKey(key: String): String = if (key.isEmpty()) key else "$key|proxy"

    private fun switchToProxy(): Boolean {
        val p = player ?: return false
        val audio = activeAudio ?: return false
        if (usingProxy) return false
        val proxyUrl = proxyUrlFor?.invoke(audio) ?: return false
        usingProxy = true
        stall.reset()
        progress.reset()
        val pos = EngineLogic.resumePositionMs(p.currentPosition, lastPositionMs)
        activeCacheKey?.takeIf { it.isNotEmpty() }?.let { removeFromCache(it) }
        p.setMediaSource(mediaSourceFor(proxyUrl, audio, null), pos)
        p.prepare()
        return true
    }

    private inline fun emit(build: (Long) -> EngineEvent) {
        val id = activeLoadId ?: return
        sink?.onEvent(build(id))
    }

    private fun urlFor(audio: ResolvedAudio): String = audio.handoff?.directUrl ?: audio.streamUrl

    private fun mediaSourceFor(
        url: String,
        audio: ResolvedAudio,
        cacheKey: String?,
    ): MediaSource {
        val handoff = audio.handoff
        if (handoff != null && url == handoff.directUrl) {
            if (directUa.size > 400) directUa.clear()
            directUa[url] = handoff.userAgent.orEmpty()
        }
        val cache = diskCache(appContext)
        val factories = dataSourceFactories(cache)
        val useCache = cache != null && !cacheKey.isNullOrEmpty()
        val item = MediaItem.Builder().setUri(url)
        if (useCache) item.setCustomCacheKey(cacheKey)
        return ProgressiveMediaSource
            .Factory(if (useCache) factories.cached!! else factories.plain, extractors)
            .setLoadErrorHandlingPolicy(MvLoadErrorPolicy())
            .createMediaSource(item.build())
    }

    private class Factories(
        val plain: DataSource.Factory,
        val cached: DataSource.Factory?,
    )

    private var factories: Factories? = null

    private var chunkingOff = false
    private val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)

    private fun dataSourceFactories(cache: SimpleCache?): Factories {
        factories?.let { return it }
        val client =
            OkHttpClient
                .Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        val http = OkHttpDataSource.Factory(client)
        val resolving: DataSource.Factory =
            ResolvingDataSource.Factory(DefaultDataSource.Factory(appContext, http)) { spec: DataSpec ->
                val ua = directUa[spec.uri.toString()]
                if (ua == null) {
                    spec
                } else {
                    val headers = HashMap(spec.httpRequestHeaders)
                    if (ua.isNotEmpty()) headers["User-Agent"] = ua
                    headers["Accept"] = "*/*"
                    spec.withRequestHeaders(headers)
                }
            }
        val source: DataSource.Factory =
            if (chunkingOff) {
                resolving
            } else {
                ChunkedAudioDataSource.Factory(resolving) { uri -> directUa.containsKey(uri.toString()) }
            }
        val cached =
            cache?.let {
                CacheDataSource
                    .Factory()
                    .setCache(it)
                    .setUpstreamDataSourceFactory(source)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            }
        return Factories(source, cached).also { factories = it }
    }

    private class MvLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(EngineLogic.LOAD_RETRY_COUNT) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val e = loadErrorInfo.exception
            if (e is HttpDataSource.InvalidResponseCodeException && !EngineLogic.isRetryableHttpStatus(e.responseCode)) {
                return C.TIME_UNSET
            }
            return super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    private fun secondsToMs(seconds: Double): Long = if (seconds.isNaN()) 0L else maxOf(0L, (seconds * 1000.0).toLong())

    companion object {
        private const val TICK_MS = 250L

        private const val PREMATURE_END_MS = 15_000L

        private const val MAX_PATIENCE_ROUNDS = 8

        private const val PURGE_DELAY_MS = 60_000L
        private const val WARM_BYTES = 512L * 1024L
        private const val FADE_STEP_MS = 50L
        private const val TRANSPORT_FADE_MS = 2_000L

        private const val ARM_WINDOW_MS = 3_000L
        private const val CACHE_BYTES = 200L * 1024L * 1024L

        private val AUDIO_ATTRS =
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

        private val directUa = ConcurrentHashMap<String, String>()

        private var diskCache: SimpleCache? = null
        private var diskCacheFailed = false

        @Synchronized
        private fun diskCache(context: Context): SimpleCache? {
            if (diskCache == null && !diskCacheFailed) {
                try {
                    diskCache =
                        SimpleCache(
                            File(context.cacheDir, "exo-audio"),
                            LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
                            StandaloneDatabaseProvider(context),
                        )
                } catch (e: RuntimeException) {
                    diskCacheFailed = true
                }
            }
            return diskCache
        }
    }
}
