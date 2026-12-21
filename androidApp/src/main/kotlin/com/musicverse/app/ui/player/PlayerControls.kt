package com.musicverse.app.ui.player

import androidx.compose.foundation.Canvas
import com.musicverse.app.designsystem.MvFade
import com.musicverse.app.designsystem.mvIconSwap
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvAnimatedFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.musicverse.app.designsystem.MvIconFx
import com.musicverse.app.designsystem.MvShuffleGlyph
import com.musicverse.app.designsystem.mvIconFx
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.shared.domain.player.RepeatMode

/**
 * Ukuran kontrol pemutar (03 §9.2: `md/lg/xl`): tombol samping 44/48/48, tombol tengah 48/64/80, ikon tengah
 * 20/28/36, ikon samping 20/28/32. Penyusutan pada `lg` (36/40 dp) TIDAK ditiru: target sentuh tetap >= D19-2.
 */
enum class PlayerControlSize(val side: Dp, val center: Dp, val centerIcon: Dp, val sideIcon: Dp) {
    Md(44.dp, 48.dp, 20.dp, 20.dp),
    Lg(48.dp, 64.dp, 28.dp, 28.dp),
    Xl(48.dp, 80.dp, 36.dp, 32.dp),
    Dock(48.dp, 48.dp, 24.dp, 24.dp),
}

/**
 * Baris kontrol pemutar: acak, sebelumnya, putar/jeda, berikutnya, ulang. Tanpa state sendiri; semua dari parameter.
 * Susunan lima tombol ini adalah komposisi saya (legacy menaruh timer di baris ini dan ulang di baris bawah, #23)
 * **[?]**; `MvTransportButton`, `MvToggleControl`, dan `MvPlayPauseButton` bisa dirakit ulang oleh layar pemutar.
 */
@Composable
fun MvPlayerControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffle: Boolean,
    repeat: RepeatMode,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    size: PlayerControlSize = PlayerControlSize.Md,
    canGoPrevious: Boolean = true,
    canGoNext: Boolean = true,
) {
    val on = stringResource(R.string.player_state_on)
    val off = stringResource(R.string.player_state_off)
    val repeatState =
        when (repeat) {
            RepeatMode.Off -> off
            RepeatMode.Once -> stringResource(R.string.player_repeat_once)
            RepeatMode.One -> stringResource(R.string.player_repeat_one)
        }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvToggleControl(
            icon = PlayerIcons.Shuffle,
            label = stringResource(R.string.player_shuffle),
            stateText = if (shuffle) on else off,
            active = shuffle,
            onClick = onShuffle,
            size = size,
            fx = MvIconFx.None,
            animatedShuffle = true,
        )
        MvTransportButton(
            icon = PlayerIcons.SkipBack,
            contentDescription = stringResource(R.string.action_previous),
            onClick = onPrevious,
            size = size,
            enabled = canGoPrevious,
            fx = MvIconFx.SkipBack,
        )
        MvPlayPauseButton(isPlaying, isLoading, onPlayPause, size.center, size.centerIcon)
        MvTransportButton(
            icon = PlayerIcons.SkipNext,
            contentDescription = stringResource(R.string.action_next),
            onClick = onNext,
            size = size,
            enabled = canGoNext,
            fx = MvIconFx.SkipNext,
        )
        MvToggleControl(
            icon = if (repeat == RepeatMode.One) PlayerIcons.RepeatOne else PlayerIcons.Repeat,
            label = stringResource(R.string.player_repeat),
            stateText = repeatState,
            active = repeat != RepeatMode.Off,
            onClick = onRepeat,
            size = size,
            fx = MvIconFx.Spin,
        )
    }
}

/** Tombol sebelumnya/berikutnya: bulat transparan, ikon `ink`, target >= D19-2. */
@Composable
fun MvTransportButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: PlayerControlSize,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fx: MvIconFx = MvIconFx.None,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    var tick by remember { mutableIntStateOf(0) }
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.9f)
                .size(maxOf(size.side, MvTheme.dims.touch))
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled) {
                    tick++
                    onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(icon, contentDescription, modifier = Modifier.mvIconFx(fx, tick), tint = MvTheme.colors.ink, size = size.sideIcon)
    }
}

/** Tombol hidup/mati (acak, ulang): aktif = warna coral + titik di bawah ikon (legacy #23). */
@Composable
fun MvToggleControl(
    icon: ImageVector,
    label: String,
    stateText: String,
    active: Boolean,
    onClick: () -> Unit,
    size: PlayerControlSize,
    modifier: Modifier = Modifier,
    activeColor: Color? = null,
    idleColor: Color? = null,
    badge: String? = null,
    fx: MvIconFx = MvIconFx.None,
    /** Ikon Acak beranimasi (jalur digambar ulang + warna + cahaya, [MvShuffleGlyph]); menggantikan [icon] dan [fx]. */
    animatedShuffle: Boolean = false,
    /** false = diredupkan dan tidak bisa diketuk (mis. tamu Dengar bareng). */
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val on = activeColor ?: c.coral
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    var tick by remember { mutableIntStateOf(0) }
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.9f)
                .size(maxOf(size.side, MvTheme.dims.touch))
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled) {
                    tick++
                    onClick()
                }
                .semantics {
                    contentDescription = label
                    stateDescription = stateText
                },
        contentAlignment = Alignment.Center,
    ) {
        val iconTint by mvAnimatedColor(if (active) on else (idleColor ?: c.inkMuted), "toggle-tint")
        val iconSwap = mvIconSwap()
        if (animatedShuffle) {
            MvShuffleGlyph(active = active, activeColor = on, idleColor = idleColor ?: c.inkMuted, size = size.sideIcon)
        } else {
            androidx.compose.animation.AnimatedContent(
                targetState = icon,
                modifier = Modifier.mvIconFx(fx, tick),
                transitionSpec = { iconSwap },
                label = "toggle-icon",
            ) { shown ->
                MvIcon(shown, contentDescription = null, tint = iconTint, size = size.sideIcon)
            }
        }
        if (badge != null) {
            // Lencana duduk di ujung garis atas ikon (titik 17,7 dari 24): di dalam lingkaran kontrol, tidak terpotong.
            val shift = size.sideIcon * (17f / 24f - 0.5f)
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset(x = shift, y = -shift)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(on),
                contentAlignment = Alignment.Center,
            ) {
                if (badge == "\u221E") {
                    val ink = c.onAccent
                    Canvas(Modifier.size(14.dp)) {
                        // `this.size` = DrawScope.size; `size` polos akan menunjuk ke parameter PlayerControlSize.
                        val w = this.size.width
                        val h = this.size.height
                        val path =
                            Path().apply {
                                moveTo(w * 0.5f, h * 0.5f)
                                cubicTo(w * 0.62f, h * 0.2f, w * 0.98f, h * 0.2f, w * 0.98f, h * 0.5f)
                                cubicTo(w * 0.98f, h * 0.8f, w * 0.62f, h * 0.8f, w * 0.5f, h * 0.5f)
                                cubicTo(w * 0.38f, h * 0.2f, w * 0.02f, h * 0.2f, w * 0.02f, h * 0.5f)
                                cubicTo(w * 0.02f, h * 0.8f, w * 0.38f, h * 0.8f, w * 0.5f, h * 0.5f)
                            }
                        drawPath(path, ink, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                } else {
                    BasicText(badge, style = MvTheme.type.label.copy(color = c.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        MvFade(active, Modifier.align(Alignment.BottomCenter)) {
            Box(
                Modifier
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .clip(shape)
                    .background(on),
            )
        }
    }
}

/** Tombol putar/jeda bulat besar (aksen); saat memuat menampilkan [MvSpinner] dan deskripsi "Memuat". */
@Composable
fun MvPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    container: Color? = null,
    content: Color? = null,
    /** false = diredupkan dan tidak bisa diketuk. */
    enabled: Boolean = true,
    /**
     * true = tamu Dengar bareng: tombol berubah jadi speaker yang membisukan/membunyikan audio di HP ini
     * (`PlaybackHost.toggleGuestMute`); [onClick] tidak dipakai. Putar/jeda tetap milik host.
     */
    guestMute: Boolean = false,
    /** Lebar tombol; lebih besar dari [size] = bentuk pil (pemutar penuh). */
    width: Dp = size,
) {
    val c = MvTheme.colors
    var tick by remember { mutableIntStateOf(0) }
    val bg = container ?: c.accent
    val fg = content ?: c.onAccent
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    val host =
        if (guestMute) {
            (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp).playbackHost
        } else {
            null
        }
    val muted = if (host != null) host.guestMuted.collectAsState().value else false
    val label =
        when {
            host != null && muted -> stringResource(R.string.together_unmute)
            host != null -> stringResource(R.string.together_mute)
            isLoading -> stringResource(R.string.player_loading)
            isPlaying -> stringResource(R.string.action_pause)
            else -> stringResource(R.string.action_play)
        }
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.95f)
                .size(width = maxOf(width, MvTheme.dims.touch), height = maxOf(size, MvTheme.dims.touch))
                .clip(shape)
                .background(bg, shape)
                .mvFocusRing(source, shape, onAccentSurface = true)
                .mvClickable(source, enabled) {
                    tick++
                    if (host != null) host.toggleGuestMute() else onClick()
                }
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val iconSwap = mvIconSwap()
        // 2 = memuat, 1 = sedang diputar (ikon jeda), 0 = berhenti (ikon putar); ikon bertukar dengan animasi.
        // Tamu Dengar bareng: 4 = dibisukan (speaker dicoret), 3 = berbunyi (speaker).
        androidx.compose.animation.AnimatedContent(
            targetState = if (host != null) (if (muted) 4 else 3) else if (isLoading) 2 else if (isPlaying) 1 else 0,
            modifier = Modifier.mvIconFx(MvIconFx.Pop, tick),
            transitionSpec = { iconSwap },
            label = "play-pause",
        ) { phase ->
            if (phase == 2) {
                MvSpinner(color = fg, size = iconSize)
            } else {
                MvIcon(
                    icon =
                        when (phase) {
                            4 -> PlayerIcons.VolumeX
                            3 -> PlayerIcons.Volume2
                            1 -> MvIcons.Pause
                            else -> MvIcons.Play
                        },
                    contentDescription = null,
                    tint = fg,
                    size = iconSize,
                )
            }
        }
    }
}

/**
 * Baris kontrol pemutar penuh: acak, sebelumnya, putar/jeda (pil putih), berikutnya, ulang.
 * Tombol aktif memakai warna aksen + titik di bawah ikon.
 */
@Composable
fun MvFullControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffle: Boolean,
    repeat: RepeatMode,
    onRepeat: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    canGoPrevious: Boolean = true,
    canGoNext: Boolean = true,
    /** true = tamu Dengar bareng: sebelumnya, berikutnya, acak, dan ulang diredupkan; putar/jeda jadi tombol bisukan. */
    locked: Boolean = false,
) {
    val c = MvTheme.colors
    val size = PlayerControlSize.Xl
    val on = stringResource(R.string.player_state_on)
    val off = stringResource(R.string.player_state_off)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvToggleControl(
            icon = PlayerIcons.Shuffle,
            label = stringResource(R.string.player_shuffle),
            stateText = if (shuffle) on else off,
            active = shuffle,
            onClick = onShuffle,
            size = PlayerControlSize.Md,
            activeColor = c.accent,
            idleColor = c.ink,
            fx = MvIconFx.None,
            animatedShuffle = true,
            enabled = !locked,
        )
        MvTransportButton(PlayerIcons.SkipBackSolid, stringResource(R.string.action_previous), onPrevious, size, enabled = canGoPrevious && !locked, fx = MvIconFx.SkipBack)
        MvPlayPauseButton(isPlaying, isLoading, onPlayPause, 60.dp, 32.dp, container = if (MvTheme.colors.isDark) Color.White else MvTheme.colors.ink, content = if (MvTheme.colors.isDark) Color.Black else MvTheme.colors.bg, guestMute = locked, width = 80.dp)
        MvTransportButton(PlayerIcons.SkipNextSolid, stringResource(R.string.action_next), onNext, size, enabled = canGoNext && !locked, fx = MvIconFx.SkipNext)
        MvRepeatToggle(repeat, onClick = onRepeat, enabled = !locked, size = PlayerControlSize.Md)
    }
}

/** Tombol ulang pemutar penuh: lencana "1" (sekali lagi) atau "∞" (ulang terus) saat aktif. */
@Composable
fun MvRepeatToggle(
    repeat: RepeatMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: PlayerControlSize = PlayerControlSize.Xl,
) {
    val c = MvTheme.colors
    val off = stringResource(R.string.player_state_off)
    val stateText =
        when (repeat) {
            RepeatMode.Off -> off
            RepeatMode.Once -> stringResource(R.string.player_repeat_once)
            RepeatMode.One -> stringResource(R.string.player_repeat_one)
        }
    MvToggleControl(
        icon = if (repeat == RepeatMode.Off) PlayerIcons.Repeat else PlayerIcons.RepeatBadged,
        label = stringResource(R.string.player_repeat),
        stateText = stateText,
        active = repeat != RepeatMode.Off,
        onClick = onClick,
        size = size,
        modifier = modifier,
        activeColor = c.accent,
        idleColor = c.ink,
        fx = MvIconFx.Spin,
        enabled = enabled,
        badge =
            when (repeat) {
                RepeatMode.Off -> null
                RepeatMode.Once -> "1"
                RepeatMode.One -> "\u221E"
            },
    )
}
