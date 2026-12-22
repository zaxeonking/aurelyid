package id.my.aurely.app.ui.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvPerf
import id.my.aurely.app.designsystem.mvSoftBlur
import id.my.aurely.app.designsystem.MvSpinner
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.ui.image.LocalMusicVideoFinder
import id.my.aurely.app.download.OfflineVideoStore
import id.my.aurely.shared.data.dto.YoutubeVideoStreamDto
import id.my.aurely.shared.data.source.YoutubeStreamSession
import id.my.aurely.shared.search.PODCAST_APPLE_ID_MARK
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.coroutines.CancellationException

private val PILL_MIN_COVER_WIDTH = 200.dp

private const val FEATHER_VIDEO_EDGES = true

internal val FullPlayerSidePadding = 24.dp

@Stable
class VideoModeState(
    val videoId: String?,
    val podcast: Boolean = false,
) {
    var wantVideo by mutableStateOf(false)
    var stream by mutableStateOf<YoutubeVideoStreamDto?>(null)
    var frameShown by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)

    var plain by mutableStateOf(false)
        private set

    var coverPlayer by mutableStateOf<id.my.aurely.app.ui.image.VideoCoverPlayer?>(null)

    internal var onFail: () -> Unit = {}

    internal var lastErrorDetail: String = ""

    internal val rejectedClients = mutableSetOf<String>()
    var attempt by mutableIntStateOf(0)
        private set

    fun select(video: Boolean) {
        wantVideo = video
        if (!video) {
            frameShown = false
            fullscreen = false
        }
    }

    fun fail() {
        rejectedClients.clear()
        wantVideo = false
        frameShown = false
        fullscreen = false
        stream = null
        onFail()
    }

    fun playbackError() {
        val current = stream
        val rejected = REJECTED_STATUS.containsMatchIn(lastErrorDetail)
        if (current != null && current.url.startsWith("http") && !plain && !rejected) {
            plain = true
            frameShown = false
            return
        }
        if (current != null && current.url.startsWith("http") && rejectedClients.add(current.userAgent)) {
            frameShown = false
            stream = null
            attempt++
        } else {
            fail()
        }
    }
}

@Composable
fun rememberVideoMode(
    trackId: String,
    title: String,
    artist: String,
    durationSec: Int?,
    session: YoutubeStreamSession,
    offline: OfflineVideoStore? = null,
    offlineVideoId: String? = null,
): VideoModeState {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.player_video_unavailable)
    val isPodcast = trackId.startsWith(PODCAST_TRACK_PREFIX)
    val finder = LocalMusicVideoFinder.current
    val enabled = !MvTheme.motion.reduce
    val pickedVideoId = if (trackId.startsWith("ytv-")) trackId.removePrefix("ytv-").ifBlank { null } else null
    val songVideoId by produceState<String?>(null, trackId, title, artist, durationSec, finder, enabled) {
        value = null
        if (SONG_VIDEO_PILL && !isPodcast && pickedVideoId == null && enabled && finder != null && title.isNotBlank()) {
            value = finder.find(title, artist, durationSec)
        }
    }
    val videoId =
        if (isPodcast) {
            trackId.removePrefix(PODCAST_TRACK_PREFIX).takeUnless { it.startsWith(PODCAST_APPLE_ID_MARK) }?.ifBlank { null }
        } else {
            offlineVideoId ?: pickedVideoId ?: songVideoId
        }
    val state =
        remember(trackId, videoId) {
            VideoModeState(videoId, isPodcast).also {
                it.onFail = { Toast.makeText(context, unavailable, Toast.LENGTH_SHORT).show() }
                if (pickedVideoId != null) it.select(true)
            }
        }

    LaunchedEffect(state) {
        val id = state.videoId ?: return@LaunchedEffect
        if (state.stream != null) return@LaunchedEffect
        delay(STREAM_PREWARM_DELAY_MS)
        if (state.stream != null || state.wantVideo) return@LaunchedEffect
        val found = resolveStream(id, state, offline, session) ?: return@LaunchedEffect
        if (state.stream == null) state.stream = found
    }
    LaunchedEffect(state, state.wantVideo, state.attempt) {
        val id = state.videoId ?: return@LaunchedEffect
        if (!state.wantVideo || state.stream != null) return@LaunchedEffect
        val found = resolveStream(id, state, offline, session)
        when {
            state.stream != null -> Unit
            found == null -> state.fail()
            else -> state.stream = found
        }
    }
    return state
}

private suspend fun resolveStream(
    id: String,
    state: VideoModeState,
    offline: OfflineVideoStore?,
    session: YoutubeStreamSession,
): YoutubeVideoStreamDto? =
    offline?.streamFor(id)
        ?: try {
            session.videoStream(id, state.rejectedClients.toSet())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

@Composable
fun VideoPlayerOwner(
    video: VideoModeState,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    speed: () -> Float,
) {
    val stream = video.stream ?: return
    if (!video.wantVideo) return
    androidx.compose.runtime.key(video, stream.url, video.plain) {
        val player =
            id.my.aurely.app.ui.image.rememberVideoCoverPlayer(
                stream = stream,
                positionMs = positionMs,
                isPlaying = isPlaying,
                speed = speed,
                onFirstFrame = {},
                onError = video::playbackError,
                plain = video.plain,
                onErrorDetail = {
                    video.lastErrorDetail = it
                },
            )
        androidx.compose.runtime.LaunchedEffect(player) {
            androidx.compose.runtime.snapshotFlow { player.shown }.first { it }
            delay(STAGE_FRAME_GRACE_MS)
            if (!video.frameShown && player.surfaces > 0) delay(STAGE_FRAME_PATIENCE_MS)
            if (!video.frameShown) video.frameShown = true
        }
        androidx.compose.runtime.DisposableEffect(player) {
            video.coverPlayer = player
            onDispose { if (video.coverPlayer === player) video.coverPlayer = null }
        }
    }
}

private const val STAGE_FRAME_GRACE_MS = 1_200L

private const val STAGE_FRAME_PATIENCE_MS = 5_000L

private const val STREAM_PREWARM_DELAY_MS = 300L

private val REJECTED_STATUS = Regex("""\b(401|403|410)\b""")

private const val SONG_VIDEO_PILL = false

private const val CONTROLS_AUTO_HIDE_MS = 1_500L

@Stable
internal class AutoHideControls {
    var visible by mutableStateOf(true)
        private set
    var tick by mutableIntStateOf(0)
        private set

    fun poke() {
        visible = true
        tick++
    }

    fun hide() {
        visible = false
    }
}

@Composable
internal fun rememberAutoHideControls(key: Any?): AutoHideControls {
    val state = remember(key) { AutoHideControls() }
    LaunchedEffect(state, state.visible, state.tick) {
        if (state.visible) {
            delay(CONTROLS_AUTO_HIDE_MS)
            state.hide()
        }
    }
    return state
}

@Composable
fun BoxScope.VideoModePill(
    video: VideoModeState,
    whileLoading: Boolean = false,
) {
    if (video.videoId == null) return
    if (video.wantVideo && !(whileLoading && !video.frameShown)) return
    BoxWithConstraints(Modifier.matchParentSize()) {
        if (maxWidth < PILL_MIN_COVER_WIDTH) return@BoxWithConstraints
        ModePill(
            videoSelected = video.wantVideo,
            loading = video.wantVideo && !video.frameShown,
            onSelect = {
                video.select(it)
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        )
    }
}

@Composable
internal fun VideoStageFrame(
    video: VideoModeState,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    modifier: Modifier = Modifier,
    front: Boolean = true,
) {
    val stream = video.stream
    val ratio = stream?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
    val controls = rememberAutoHideControls(video)
    val (gestures, fast) = rememberVideoGestures(video.podcast && !video.fullscreen) { controls.poke() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .bleedHorizontal(FullPlayerSidePadding)
                .aspectRatio(ratio.coerceIn(0.56f, 2.4f))
                .then(gestures)
                .then(if (FEATHER_VIDEO_EDGES) Modifier.feather(top = 0.16f, bottom = 0.16f) else Modifier),
        ) {
            val coverPlayer = video.coverPlayer
            if (coverPlayer != null && !video.fullscreen) {
                id.my.aurely.app.ui.image.VideoCoverSurface(coverPlayer, Modifier.fillMaxSize(), onDrawn = { video.frameShown = true },
                    priority =
                        if (front) id.my.aurely.app.ui.image.VIDEO_SURFACE_STAGE else id.my.aurely.app.ui.image.VIDEO_SURFACE_HIDDEN,
                )
                LaunchedEffect(coverPlayer, video.frameShown) {
                    if (video.frameShown) {
                        delay(700)
                        coverPlayer.nudgeFrame()
                    }
                }
            }
            if (fast) FastBadge(Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
            if (video.podcast && !video.fullscreen && controls.visible && !fast) {
                SkipButtons(Modifier.align(Alignment.Center), onUsed = controls::poke)
            }
        }
        if (!video.fullscreen) {
            androidx.compose.animation.AnimatedVisibility(
                visible = controls.visible,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300)),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Box(Modifier.fillMaxWidth().height(40.dp)) {
                    ModePill(
                        videoSelected = true,
                        loading = !video.frameShown,
                        onSelect = { controls.poke(); video.select(it) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MvIconButton(
                            PlayerIcons.Maximize,
                            stringResource(R.string.player_video_fullscreen),
                            { controls.poke(); video.fullscreen = true },
                            tint = Color.White,
                            boxSize = 40.dp,
                            iconSize = 20.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VideoBackdrop(
    tint: Color,
    still: (@Composable BoxScope.() -> Unit)?,
    bleedTop: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .bleed(horizontal = FullPlayerSidePadding, top = bleedTop)
            .feather(top = 0f, bottom = 0.2f),
    ) {
        Box(Modifier.matchParentSize().background(tint.copy(alpha = 0.35f)))
        if (still != null && MvPerf.blurOn) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
                    .mvSoftBlur(),
                content = still,
            )
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.38f)))
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.45f to Color.Transparent, 0.9f to Color.Black.copy(alpha = 0.55f)),
            ),
        )
    }
}

@Composable
private fun ModePill(
    videoSelected: Boolean,
    loading: Boolean,
    onSelect: (video: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.42f)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillSegment(stringResource(R.string.player_mode_audio), selected = !videoSelected, spinner = false) { onSelect(false) }
        PillSegment(stringResource(R.string.player_mode_video), selected = videoSelected, spinner = loading) { onSelect(true) }
    }
}

@Composable
private fun PillSegment(
    label: String,
    selected: Boolean,
    spinner: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White.copy(alpha = 0.24f) else Color.Transparent)
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (spinner) MvSpinner(Color.White, 14.dp)
        BasicText(
            label,
            style = MvTheme.type.body.copy(color = Color.White, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        )
    }
}

internal fun Modifier.bleedHorizontal(horizontal: Dp): Modifier =
    layout { measurable, constraints ->
        val h = horizontal.roundToPx()
        val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * h, maxWidth = constraints.maxWidth + 2 * h))
        layout(constraints.maxWidth, p.height) { p.place(-h, 0) }
    }

internal fun Modifier.bleed(horizontal: Dp, top: Dp): Modifier =
    layout { measurable, constraints ->
        val h = horizontal.roundToPx()
        val t = top.roundToPx()
        val p = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * h, constraints.maxHeight + t))
        layout(constraints.maxWidth, constraints.maxHeight) { p.place(-h, -t) }
    }

internal fun Modifier.feather(top: Float, bottom: Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val stops = ArrayList<Pair<Float, Color>>(4)
            stops += (0f to if (top > 0f) Color.Transparent else Color.Black)
            if (top > 0f) stops += (top to Color.Black)
            if (bottom > 0f) stops += ((1f - bottom) to Color.Black)
            stops += (1f to if (bottom > 0f) Color.Transparent else Color.Black)
            drawRect(Brush.verticalGradient(*stops.toTypedArray()), blendMode = BlendMode.DstIn)
        }
