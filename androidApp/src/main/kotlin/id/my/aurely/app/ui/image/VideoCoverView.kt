@file:OptIn(UnstableApi::class)

package id.my.aurely.app.ui.image

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.data.dto.VIDEO_STEP_DOWN_MIN_HEIGHT
import id.my.aurely.shared.data.dto.YoutubeVideoStreamDto
import id.my.aurely.shared.domain.player.proxy.PlaybackBandwidthMeter
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max

private const val HARD_SYNC_MS = 1_500L

private const val SETTLED_MS = 40L

private const val CATCH_UP_MS = 2_500f
private const val MAX_NUDGE = 0.12f

private const val BACK_BUFFER_MS = 12_000

private const val FIRST_NUDGE_MS = 350L
private const val NEXT_NUDGE_MS = 900L
private const val NUDGE_WAIT_MS = 4_000L

private const val SEEK_GIVE_UP_MS = 9_000L

private const val MAX_LEAD_MS = 3_000L

private const val MIN_SEEK_GAP_MS = 3_000L
private const val HARD_SEEK_ALWAYS_MS = 8_000L

private object VideoHttp {
    val client: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

private const val SYNC_POLL_MS = 250L

private const val SONG_JUMP_MS = 1_000L

private const val JUMP_MIN_GAP_MS = 600L

private const val SURFACE_GRACE_MS = 1_500L

private const val LINGER_MS = 1_500L

private const val DROPPED_FRAMES_TO_STEP_DOWN = 45
private const val DROPPED_WINDOW_MS = 10_000L

private const val STALLS_TO_STEP_DOWN = 3
private const val STALL_WINDOW_MS = 30_000L

internal object VideoDeviceCap {
    @Volatile var maxHeight: Int = Int.MAX_VALUE
        private set

    fun lower(to: Int) {
        if (to < maxHeight) maxHeight = to
    }
}

internal fun YoutubeVideoStreamDto.pickUnder(cap: Int): YoutubeVideoStreamDto =
    if (height <= cap) this else lowerSteps.firstOrNull { it.height <= cap } ?: lowerSteps.lastOrNull() ?: this

internal enum class SyncMode {
    Follow,

    Hold,

    Jump,
}

private object VideoCoverThread {
    val handler: Handler by lazy { Handler(HandlerThread("MvVideoCover").apply { start() }.looper) }
}

@Composable
fun rememberVideoCoverPlayer(
    stream: YoutubeVideoStreamDto,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    speed: () -> Float,
    onFirstFrame: () -> Unit,
    onError: () -> Unit,
    plain: Boolean = false,
    onErrorDetail: (String) -> Unit = {},
): VideoCoverPlayer {
    val context = LocalContext.current
    val view = LocalView.current
    var foreground by remember { mutableStateOf(true) }
    val currentPosition by rememberUpdatedState(positionMs)
    val currentPlaying by rememberUpdatedState(isPlaying)
    val currentSpeed by rememberUpdatedState(speed)
    val frameCallback by rememberUpdatedState(onFirstFrame)
    val errorCallback by rememberUpdatedState(onError)
    val errorDetail by rememberUpdatedState(onErrorDetail)

    val isHttp = stream.url.startsWith("http")
    val upstream: DataSource.Factory =
        remember(stream.url, plain) {
            val http =
                OkHttpDataSource.Factory(VideoHttp.client)
                    .setUserAgent(stream.userAgent)
                    .setDefaultRequestProperties(mapOf("Accept" to "*/*"))
            if (plain) http else ChunkedDataSource.Factory(http)
        }
    val lease =
        remember(stream.url, plain) {
            VideoCoverLease("${stream.url}|$plain") {
                VideoCoverPlayer(
                    context = context,
                    stream = stream,
                    plain = plain,
                    upstream = upstream,
                    startMs = currentPosition().coerceAtLeast(0L),
                    firstFrame = {},
                    failed = {},
                )
            }
        }
    val holder = lease.player
    SideEffect {
        holder.onFirstFrame = { frameCallback() }
        holder.onError = { detail ->
            errorDetail(detail)
            errorCallback()
        }
    }
    LaunchedEffect(holder) { if (holder.shown) frameCallback() }

    val playingUrl = holder.playingUrl
    LaunchedEffect(holder, playingUrl) {
        if (!isHttp || plain) return@LaunchedEffect
        var fraction: Double? = null
        var tries = 0
        while (tries < 40 && fraction == null) {
            fraction = holder.readyFraction
            if (fraction == null) delay(250)
            tries++
        }
        prefetchWholeVideo(context, playingUrl, upstream, fraction)
    }

    DisposableEffect(holder) {
        val owner: LifecycleOwner? = view.findViewTreeLifecycleOwner()
        val observer =
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    foreground = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    foreground = false
                }
            }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(holder) {
        var lastTarget = Long.MIN_VALUE
        var lastAt = 0L
        var lastSongPlaying = false
        var holding = false
        var emptySince = 0L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val target = currentPosition()
            val songSpeed = currentSpeed()
            val songPlaying = currentPlaying()

            val moved = if (lastSongPlaying) ((now - lastAt) * songSpeed).toLong() else 0L
            val jumped = lastTarget != Long.MIN_VALUE && abs(target - (lastTarget + moved)) > SONG_JUMP_MS
            val mode =
                when {
                    jumped -> {
                        holding = true
                        SyncMode.Hold
                    }
                    holding -> {
                        holding = false
                        SyncMode.Jump
                    }
                    else -> SyncMode.Follow
                }

            if (holder.surfaces > 0) {
                emptySince = 0L
            } else if (emptySince == 0L) {
                emptySince = now
            }
            val attached = holder.surfaces > 0 || (emptySince != 0L && now - emptySince < SURFACE_GRACE_MS)

            holder.sync(target, songSpeed, foreground && attached && songPlaying, mode)
            lastTarget = target
            lastAt = now
            lastSongPlaying = songPlaying
            delay(SYNC_POLL_MS)
        }
    }

    return holder
}

@Stable
class VideoCoverPlayer internal constructor(
    context: Context,
    internal val stream: YoutubeVideoStreamDto,
    private val plain: Boolean,
    private val upstream: DataSource.Factory,
    startMs: Long,
    firstFrame: () -> Unit,
    failed: (String) -> Unit,
) {
    @Volatile internal var onFirstFrame: () -> Unit = firstFrame

    @Volatile internal var onError: (String) -> Unit = failed

    internal var shown by mutableStateOf(false)

    internal var playingUrl by mutableStateOf(stream.pickUnder(VideoDeviceCap.maxHeight).url)
        private set

    var playingHeight by mutableIntStateOf(stream.pickUnder(VideoDeviceCap.maxHeight).height)
        private set

    var isStalled by mutableStateOf(false)
        private set

    internal var surfaces by mutableIntStateOf(0)

    @Volatile internal var readyFraction: Double? = null
        private set

    private val appContext = context.applicationContext
    private val handler = VideoCoverThread.handler
    private val main = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null

    private val textures = ArrayList<SurfaceTexture>()
    private val surfaceOf = HashMap<SurfaceTexture, Surface>()
    private val priorityOf = HashMap<SurfaceTexture, Int>()
    private var owner: SurfaceTexture? = null
    private var seekStartedAt = 0L
    private var seekLatencyMs = 600.0
    private var lastHardSeekAt = 0L
    private var speed = 1f

    private var current: YoutubeVideoStreamDto = stream.pickUnder(VideoDeviceCap.maxHeight)
    private val ladder: List<YoutubeVideoStreamDto> = stream.lowerSteps
    private var wasReady = false
    private val stalls = ArrayList<Long>()

    @Volatile private var released = false

    @Volatile private var hasFrame = false

    private val listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING && wasReady && seekStartedAt == 0L && player?.playWhenReady == true) {
                    wasReady = false
                    noteStall()
                }
                if (playbackState == Player.STATE_READY) {
                    wasReady = true
                    if (seekStartedAt != 0L) {
                        val took = SystemClock.elapsedRealtime() - seekStartedAt
                        seekLatencyMs = seekLatencyMs * 0.6 + took * 0.4
                        seekStartedAt = 0L
                    }
                    val p = player
                    if (p != null && readyFraction == null && p.duration > 0L) readyFraction = p.currentPosition.toDouble() / p.duration
                }
                publishStall()
            }

            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) = publishStall()

            override fun onRenderedFirstFrame() {
                hasFrame = true
                main.post {
                    if (released) return@post
                    shown = true
                    onFirstFrame()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isDecoderError(error) && stepDown(byDecoder = true)) return
                val cause = error.cause
                val detail = "${error.errorCodeName} ${cause?.javaClass?.simpleName}: ${cause?.message?.take(80)}"
                main.post { if (!released) onError(detail) }
            }
        }

    private val frameWatch =
        object : AnalyticsListener {
            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long,
            ) {
                if (droppedFrames >= DROPPED_FRAMES_TO_STEP_DOWN && elapsedMs in 1..DROPPED_WINDOW_MS) stepDown(byDecoder = true)
            }
        }

    init {
        handler.post {
            if (released) return@post
            player = buildPlayer(startMs)
        }
    }

    private fun isDecoderError(error: PlaybackException) =
        error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

    private fun noteStall() {
        val now = SystemClock.elapsedRealtime()
        stalls.removeAll { now - it > STALL_WINDOW_MS }
        stalls.add(now)
        if (stalls.size >= STALLS_TO_STEP_DOWN) {
            stalls.clear()
            stepDown(byDecoder = false)
        }
    }

    private fun stepDown(byDecoder: Boolean): Boolean {
        val p = player ?: return false
        val next = ladder.firstOrNull { it.height < current.height && it.height >= VIDEO_STEP_DOWN_MIN_HEIGHT } ?: return false
        if (byDecoder) VideoDeviceCap.lower(next.height)
        current = next
        val position = p.currentPosition.coerceAtLeast(0L)
        val duration = p.duration
        seekStartedAt = SystemClock.elapsedRealtime()
        wasReady = false
        stalls.clear()
        p.setMediaItem(itemFor(next), position)
        p.prepare()
        if (duration > 0L) readyFraction = position.toDouble() / duration
        main.post {
            if (released) return@post
            playingHeight = next.height
            playingUrl = next.url
        }
        return true
    }

    private fun itemFor(s: YoutubeVideoStreamDto): MediaItem {
        val cached = s.url.startsWith("http") && !plain
        return MediaItem.Builder()
            .setUri(s.url)
            .apply { if (cached) setCustomCacheKey(VideoCache.keyFor(s.url)) }
            .build()
    }

    private fun buildPlayer(startMs: Long): ExoPlayer {
        val cached = current.url.startsWith("http") && !plain
        val base = if (cached) VideoCache.playerFactory(appContext, upstream) else upstream
        val item = itemFor(current)
        return ExoPlayer.Builder(appContext, DefaultRenderersFactory(appContext).setEnableDecoderFallback(true))
            .setLooper(handler.looper)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .apply {
                        if (PlaybackBandwidthMeter.isCautious()) {
                            setBufferDurationsMs(30_000, 90_000, 1_500, 6_000)
                        } else {
                            setBufferDurationsMs(15_000, 50_000, 500, 4_000)
                        }
                    }
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .setBackBuffer(BACK_BUFFER_MS, true)
                    .build(),
            )
            .setMediaSourceFactory(DefaultMediaSourceFactory(appContext).setDataSourceFactory(DefaultDataSource.Factory(appContext, base)))
            .build()
            .apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                repeatMode = Player.REPEAT_MODE_ONE
                addListener(listener)
                addAnalyticsListener(frameWatch)
                owner?.let { surfaceOf[it] }?.let(::setVideoSurface)
                setMediaItem(item, startMs)
                prepare()
                playWhenReady = false
            }
    }

    internal fun sync(
        targetMs: Long,
        songSpeed: Float,
        playing: Boolean,
        mode: SyncMode = SyncMode.Follow,
    ) {
        val sampledAt = SystemClock.elapsedRealtime()
        handler.post { syncNow(targetMs, songSpeed, playing, sampledAt, mode) }
    }

    internal fun attach(texture: SurfaceTexture, priority: Int) =
        handler.post {
            if (released || texture in textures) return@post
            textures.add(texture)
            surfaceOf[texture] = Surface(texture)
            priorityOf[texture] = priority
            giveToTop()
        }

    internal fun setPriority(texture: SurfaceTexture, priority: Int) =
        handler.post {
            if (released || texture !in textures || priorityOf[texture] == priority) return@post
            priorityOf[texture] = priority
            giveToTop()
        }

    private fun topTexture(): SurfaceTexture? {
        var top: SurfaceTexture? = null
        for (t in textures) if (top == null || (priorityOf[t] ?: 0) >= (priorityOf[top] ?: 0)) top = t
        return top
    }

    private fun giveToTop() {
        val top = topTexture() ?: return
        if (top !== owner) showOn(top)
    }

    internal fun detach(
        texture: SurfaceTexture,
        onFreed: () -> Unit,
    ) = handler.post {
        textures.remove(texture)
        val surface = surfaceOf.remove(texture)
        priorityOf.remove(texture)
        if (owner === texture) {
            val next = topTexture()
            if (next != null) {
                showOn(next)
            } else {
                surface?.let { player?.clearVideoSurface(it) }
                owner = null
            }
        }
        surface?.release()
        main.post(onFreed)
    }

    private fun showOn(texture: SurfaceTexture) {
        owner = texture
        val p = player
        surfaceOf[texture]?.let { p?.setVideoSurface(it) }
        if (p != null && hasFrame) {
            seekStartedAt = SystemClock.elapsedRealtime()
            p.seekTo(p.currentPosition)
        }
    }

    internal fun nudgeFrame() =
        handler.post {
            val p = player
            if (released || p == null || owner == null) return@post
            val now = SystemClock.elapsedRealtime()
            if (seekStartedAt != 0L && now - seekStartedAt < NUDGE_WAIT_MS && p.playbackState == Player.STATE_BUFFERING) return@post
            seekStartedAt = now
            p.seekTo(p.currentPosition)
        }

    private fun syncNow(
        targetMs: Long,
        songSpeed: Float,
        playing: Boolean,
        sampledAt: Long,
        mode: SyncMode,
    ) {
        val p = player ?: return
        if (p.playWhenReady != playing) p.playWhenReady = playing
        val duration = p.duration
        if (duration <= 0L) {
            setSpeed(p, songSpeed)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val expected = targetMs + if (playing) ((now - sampledAt) * songSpeed).toLong() else 0L
        if (expected < 0L || expected > duration) {
            setSpeed(p, songSpeed)
            return
        }
        if (mode == SyncMode.Hold) return
        if (mode == SyncMode.Jump && abs(p.currentPosition - expected) > JUMP_MIN_GAP_MS) {
            val lead = if (playing) (seekLatencyMs * songSpeed).toLong().coerceIn(0L, MAX_LEAD_MS) else 0L
            seekStartedAt = now
            lastHardSeekAt = now
            p.seekTo((expected + lead).coerceAtMost(duration - 1L))
            setSpeed(p, songSpeed)
            return
        }
        if (p.playbackState == Player.STATE_BUFFERING) {
            if (seekStartedAt != 0L && now - seekStartedAt > SEEK_GIVE_UP_MS) seekStartedAt = 0L
            return
        }
        val drift = p.currentPosition - expected
        val gap = abs(drift)
        val hard = gap > HARD_SEEK_ALWAYS_MS || (gap > HARD_SYNC_MS && now - lastHardSeekAt > MIN_SEEK_GAP_MS)
        if (hard) {
            val lead = if (playing) (seekLatencyMs * songSpeed).toLong().coerceIn(0L, MAX_LEAD_MS) else 0L
            seekStartedAt = now
            lastHardSeekAt = now
            p.seekTo((expected + lead).coerceAtMost(duration - 1L))
            setSpeed(p, songSpeed)
            return
        }
        val nudge = if (!playing || gap < SETTLED_MS) 0f else (-drift / CATCH_UP_MS).coerceIn(-MAX_NUDGE, MAX_NUDGE)
        setSpeed(p, songSpeed * (1f + nudge))
    }

    private fun setSpeed(
        p: ExoPlayer,
        value: Float,
    ) {
        if (abs(value - speed) < 0.004f) return
        speed = value
        p.setPlaybackSpeed(value)
    }

    private fun publishStall() {
        val p = player ?: return
        val stalled = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
        main.post { if (!released) isStalled = stalled }
    }

    internal fun park() = handler.post { player?.playWhenReady = false }

    internal fun release() {
        if (released) return
        released = true
        handler.post {
            player?.removeAnalyticsListener(frameWatch)
            player?.removeListener(listener)
            player?.release()
            player = null
            surfaceOf.values.forEach { it.release() }
            surfaceOf.clear()
            textures.clear()
            owner = null
        }
    }

}

@Stable
internal class VideoCoverLease(
    private val key: String,
    create: () -> VideoCoverPlayer,
) : RememberObserver {
    val player: VideoCoverPlayer = VideoCoverSessions.acquire(key, create)
    private var released = false

    private fun drop() {
        if (released) return
        released = true
        VideoCoverSessions.release(key, player)
    }

    override fun onRemembered() = Unit

    override fun onForgotten() = drop()

    override fun onAbandoned() = drop()
}

internal object VideoCoverSessions {
    private class Entry(val player: VideoCoverPlayer) {
        var users = 0
        var pendingRelease: Runnable? = null
    }

    private val entries = HashMap<String, Entry>()
    private val main = Handler(Looper.getMainLooper())

    fun acquire(
        key: String,
        create: () -> VideoCoverPlayer,
    ): VideoCoverPlayer {
        entries.entries.removeAll { (otherKey, other) ->
            val idle = otherKey != key && other.users == 0
            if (idle) {
                other.pendingRelease?.let(main::removeCallbacks)
                other.player.release()
            }
            idle
        }
        val entry = entries.getOrPut(key) { Entry(create()) }
        entry.pendingRelease?.let(main::removeCallbacks)
        entry.pendingRelease = null
        entry.users += 1
        return entry.player
    }

    fun release(
        key: String,
        player: VideoCoverPlayer,
    ) {
        val entry = entries[key]?.takeIf { it.player === player } ?: return
        entry.users -= 1
        if (entry.users > 0) return
        player.park()
        val drop =
            Runnable {
                if (entry.users == 0 && entries[key] === entry) {
                    entries.remove(key)
                    player.release()
                }
            }
        entry.pendingRelease = drop
        main.postDelayed(drop, LINGER_MS)
    }
}

@Composable
fun VideoCoverSurface(
    holder: VideoCoverPlayer,
    modifier: Modifier = Modifier,
    onDrawn: (() -> Unit)? = null,
    priority: Int = VIDEO_SURFACE_COVER,
) {
    val stream = holder.stream
    var texture by remember(holder) { mutableStateOf<SurfaceTexture?>(null) }
    val priorityNow by rememberUpdatedState(priority)
    LaunchedEffect(holder, texture, priority) { texture?.let { holder.setPriority(it, priority) } }
    DisposableEffect(holder) {
        holder.surfaces++
        onDispose { holder.surfaces-- }
    }
    var drawn by remember(holder) { mutableStateOf(false) }
    LaunchedEffect(holder) {
        var tries = 0
        delay(FIRST_NUDGE_MS)
        while (!drawn && tries < 8) {
            holder.nudgeFrame()
            tries++
            delay(NEXT_NUDGE_MS)
        }
    }
    val onDrawnNow by rememberUpdatedState(onDrawn)
    val alpha by animateFloatAsState(if (drawn) 1f else 0f, tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard), label = "videoCoverAlpha")
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val scale = max(maxWidth.value / stream.width, maxHeight.value / stream.height)
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener =
                        VideoTexture(
                            holder,
                            priority = { priorityNow },
                            onAvailable = {
                                drawn = false
                                texture = it
                            },
                            onFrame = {
                                if (!drawn) {
                                    drawn = true
                                    onDrawnNow?.invoke()
                                }
                            },
                        )
                }
            },
            modifier = Modifier.requiredSize((stream.width * scale).dp, (stream.height * scale).dp).alpha(alpha.coerceAtLeast(MIN_TEXTURE_ALPHA)),
        )
    }
}

private class VideoTexture(
    private val holder: VideoCoverPlayer,
    private val priority: () -> Int,
    private val onAvailable: (SurfaceTexture) -> Unit,
    private val onFrame: () -> Unit,
) : TextureView.SurfaceTextureListener {
    override fun onSurfaceTextureAvailable(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        onAvailable(texture)
        holder.attach(texture, priority())
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        holder.detach(texture) { texture.release() }
        return false
    }

    override fun onSurfaceTextureSizeChanged(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = onFrame()
}

internal const val VIDEO_SURFACE_HIDDEN = -1
internal const val VIDEO_SURFACE_COVER = 0
internal const val VIDEO_SURFACE_STAGE = 1
internal const val VIDEO_SURFACE_FULLSCREEN = 2

private const val MIN_TEXTURE_ALPHA = 0.02f
