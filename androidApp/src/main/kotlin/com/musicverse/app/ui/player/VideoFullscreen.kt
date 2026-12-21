package com.musicverse.app.ui.player

import kotlinx.coroutines.launch
import com.musicverse.app.designsystem.mvStrokeIcon
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.MusicVerseApp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import android.provider.Settings
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.appearance.MvSystemBars
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.VideoCoverSurface
import kotlinx.coroutines.delay

private const val FULLSCREEN_CONTROLS_MS = 3_000L

/** Video layar penuh MIRING: activity diputar ke landscape selama layar ini tampil, lalu dikembalikan. */
@Composable
fun MvVideoFullscreen(
    video: VideoModeState,
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    locked: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val stream = video.stream
    val ratio = stream?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
    val exit = { video.fullscreen = false }
    BackHandler(onBack = exit)

    // Video tegak (mis. 9:16) tidak dipaksa miring.
    DisposableEffect(context, ratio >= 1f) {
        val activity = context.findActivity()
        val previous = activity?.requestedOrientation
        if (ratio >= 1f) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (previous != null) activity?.requestedOrientation = previous }
    }
    DisposableEffect(view) {
        val window = context.findActivity()?.window
        MvSystemBars.hideStatusBar = true
        window?.let(MvSystemBars::applyAppDefault)
        onDispose {
            MvSystemBars.hideStatusBar = false
            window?.let(MvSystemBars::applyAppDefault)
            view.keepScreenOn = false
        }
    }
    LaunchedEffect(isPlaying) { view.keepScreenOn = isPlaying }

    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    LaunchedEffect(controls, touch, isPlaying) {
        if (controls && isPlaying) {
            delay(FULLSCREEN_CONTROLS_MS)
            controls = false
        }
    }

    var screenLocked by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    val host = (context.applicationContext as MusicVerseApp).playbackHost
    val speed by host.speed.speed.collectAsState()
    val scope = rememberCoroutineScope()
    val volume = rememberSystemVolume()
    LaunchedEffect(controls) {
        while (controls) {
            volume.refresh()
            delay(500)
        }
    }
    // Kecerahan hanya untuk layar ini; dikembalikan saat keluar.
    val window = remember(context) { context.findActivity()?.window }
    val original = remember(window) { window?.attributes?.screenBrightness ?: -1f }
    var brightness by remember {
        mutableFloatStateOf(
            original.takeIf { it >= 0f }
                ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f),
        )
    }

    fun setBrightness(value: Float) {
        brightness = value
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = value.coerceAtLeast(0.01f) } }
    }
    DisposableEffect(window) {
        onDispose { window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = original } } }
    }

    val (gestures, fast) = rememberVideoGestures(video.podcast) { controls = !controls }
    // Terkunci: ketukan hanya memunculkan tombol buka kunci, tanpa gestur lain.
    val lockedTap = Modifier.pointerInput(Unit) { detectTapGestures { controls = !controls } }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).then(if (screenLocked) lockedTap else gestures),
        contentAlignment = Alignment.Center,
    ) {
        val coverPlayer = video.coverPlayer
        if (coverPlayer != null) {
            val wider = maxWidth / maxHeight > ratio
            val byWidth = if (zoom) wider else !wider
            val w = if (byWidth) maxWidth else maxHeight * ratio
            Box(Modifier.requiredSize(w, w / ratio)) { VideoCoverSurface(coverPlayer, Modifier.fillMaxSize()) }
        } else {
            MvSpinner(Color.White, 32.dp)
        }
        if (fast) FastBadge(Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            if (screenLocked) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(16.dp)) {
                    MvIconButton(
                        LockedIcon,
                        stringResource(R.string.video_fs_unlock),
                        { screenLocked = false; touch++ },
                        modifier = Modifier.align(Alignment.TopEnd),
                        tint = Color.White,
                        boxSize = 48.dp,
                        iconSize = 28.dp,
                    )
                }
                return@AnimatedVisibility
            }
            val dim = if (locked) 0.4f else 1f
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).windowInsetsPadding(WindowInsets.displayCutout).windowInsetsPadding(WindowInsets.statusBars)) {
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Column(Modifier.weight(1f).padding(end = 16.dp)) {
                        BasicText(title, style = MvTheme.type.rowTitle.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicText(subtitle, style = MvTheme.type.body.copy(color = Color.White.copy(alpha = 0.75f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    MvIconButton(UnlockedIcon, stringResource(R.string.video_fs_lock), { screenLocked = true; touch++ }, tint = Color.White, boxSize = 48.dp, iconSize = 26.dp)
                }
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MvIconButton(PlayerIcons.SkipBack, stringResource(R.string.video_fs_prev), { if (!locked) { touch++; onPrevious() } }, tint = Color.White.copy(alpha = dim), boxSize = 56.dp, iconSize = 32.dp)
                    if (video.podcast) SkipText("-10", dim) { if (!locked) { touch++; host.skipBy(-10) } }
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(alpha = dim))
                            .clickable(role = Role.Button) { if (!locked) { touch++; onPlayPause() } },
                        contentAlignment = Alignment.Center,
                    ) {
                        MvIcon(
                            if (isPlaying) MvIcons.Pause else MvIcons.Play,
                            contentDescription = stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
                            tint = Color.Black,
                            size = 34.dp,
                        )
                    }
                    if (video.podcast) SkipText("+10", dim) { if (!locked) { touch++; host.skipBy(10) } }
                    MvIconButton(PlayerIcons.SkipNext, stringResource(R.string.video_fs_next), { if (!locked) { touch++; onNext() } }, tint = Color.White.copy(alpha = dim), boxSize = 56.dp, iconSize = 32.dp)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                    FlagshipSeekBar(positionMs = positionMs, durationMs = durationMs, onSeek = { touch++; onSeek(it) }, enabled = !locked)
                    // Cahaya dan suara = penggeser mendatar di bawah bar progres, jadi tidak menimpa tombol apa pun.
                    val levels: @Composable () -> Unit = {
                        LevelSlider(brightness, SunIcon, stringResource(R.string.video_fs_brightness)) {
                            touch++
                            setBrightness(it)
                        }
                        LevelSlider(
                            volume.index.toFloat() / volume.max,
                            if (volume.index > 0) PlayerIcons.Volume2 else PlayerIcons.VolumeX,
                            stringResource(R.string.video_fs_volume),
                        ) {
                            touch++
                            volume.setFraction(it)
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        // Layar sempit (video tegak): penggeser mendapat barisnya sendiri.
                        val wide = maxWidth >= 600.dp
                        Column(Modifier.fillMaxWidth()) {
                            if (!wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { levels() }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { levels() }
                                Spacer(Modifier.weight(1f))
                                BasicText(
                                    "${speed.toString().removeSuffix(".0")}x",
                                    style = MvTheme.type.button.copy(color = Color.White.copy(alpha = dim)),
                                    modifier =
                                        Modifier.clip(CircleShape).clickable(role = Role.Button) {
                                            if (!locked) {
                                                touch++
                                                val next = SPEED_CYCLE.firstOrNull { it > speed } ?: SPEED_CYCLE.first()
                                                scope.launch { host.speed.set(next) }
                                            }
                                        }.padding(16.dp),
                                )
                                MvIconButton(ZoomIcon, stringResource(R.string.video_fs_zoom), { zoom = !zoom; touch++ }, tint = Color.White, boxSize = 48.dp, iconSize = 24.dp)
                                MvIconButton(PlayerIcons.Minimize, stringResource(R.string.player_video_fullscreen_exit), exit, tint = Color.White, boxSize = 48.dp, iconSize = 24.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SPEED_CYCLE = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
private val LockedIcon = mvStrokeIcon("Locked", "M5 11 H19 V21 H5 Z M8 11 V7 C8 2 16 2 16 7 V11")
private val UnlockedIcon = mvStrokeIcon("Unlocked", "M5 11 H19 V21 H5 Z M8 11 V7 C8 2 16 2 16 7")
private val SunIcon = mvStrokeIcon("Sun", "M8 12 C8 7 16 7 16 12 C16 17 8 17 8 12 Z M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6 6 M18 18 L19 19 M19 5 L18 6 M6 18 L5 19")
private val ZoomIcon = mvStrokeIcon("Zoom", "M3 5 H21 V19 H3 Z M7 11 V9 H10 M17 13 V15 H14")

@Composable
private fun SkipText(
    label: String,
    alpha: Float,
    onClick: () -> Unit,
) {
    Box(Modifier.size(56.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        BasicText(label, style = MvTheme.type.sectionTitle.copy(color = Color.White.copy(alpha = alpha)))
    }
}

/** Penggeser mendatar ringkas: ikon lalu garis tipis berkenop. Ketuk atau seret. */
@Composable
private fun LevelSlider(
    value: Float,
    icon: ImageVector,
    description: String,
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val level = value.coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MvIcon(icon, contentDescription = description, tint = Color.White, size = 20.dp)
        Canvas(
            Modifier
                .size(120.dp, 40.dp)
                .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { event, _ ->
                        event.consume()
                        change((event.position.x / size.width).coerceIn(0f, 1f))
                    }
                },
        ) {
            val y = size.height / 2f
            val knob = 6.dp.toPx()
            val x = knob + (size.width - knob * 2f) * level
            drawLine(Color.White.copy(alpha = 0.3f), Offset(knob, y), Offset(size.width - knob, y), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, Offset(knob, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, knob, Offset(x, y))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    this as? Activity ?: (this as? ContextWrapper)?.baseContext?.findActivity()
