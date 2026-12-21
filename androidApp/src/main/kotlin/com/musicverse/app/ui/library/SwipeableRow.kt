package com.musicverse.app.ui.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.library.SWIPE_EDGE_DP
import com.musicverse.shared.library.SwipeDirection
import com.musicverse.shared.library.SwipeHint
import com.musicverse.shared.library.isInSwipeEdgeZone
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** Jarak geser (dp) yang membuat geser "siap" dan dipilih saat jari dilepas (legacy `SWIPE_MIN_PX`). */
private const val SWIPE_MIN_DP = 64f

/** Baris paling jauh ikut jari (dp); lebih dari itu tertahan (legacy `MAX_OFFSET_PX`). */
private const val MAX_OFFSET_DP = 96f

/** Baris ikut jari 0,6 kali jarak geser (legacy `paint`). */
private const val FOLLOW = 0.6f

/**
 * Geser kanan/kiri pada satu baris (legacy `useSwipeSelect` + `useTrackSwipe`): baris ikut jari dengan efek karet,
 * mengecil tipis, diberi bingkai aksen yang makin jelas sampai "siap" (getar sekali), lalu kembali dengan pegas.
 * Aksi dipanggil saat jari DILEPAS setelah melewati ambang. Gerakan tegak tetap menggulir daftar
 * (`detectHorizontalDragGestures` hanya mengambil gestur mendatar).
 *
 * Geser yang dimulai dalam 24 dp dari tepi layar kiri/kanan diabaikan (gestur Kembali sistem). Gerak dikurangi
 * (`MvTheme.motion.reduce`: pengaturan aplikasi ATAU sistem): baris tetap ikut jari dan getar tetap ada, tetapi tanpa
 * pegas balik dan tanpa efek mengecil/membesar; baris langsung kembali saat jari dilepas **[?]** (legacy hanya
 * tercatat \"melewati animasi\"; bentuk persisnya belum terbaca).
 */
@Composable
fun SwipeableRow(
    hintFor: (SwipeDirection) -> SwipeHint,
    onSwipe: (SwipeDirection) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val minPx = with(density) { SWIPE_MIN_DP.dp.toPx() }
    val maxOffsetPx = with(density) { MAX_OFFSET_DP.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val reduce = MvTheme.motion.reduce
    val edgePx = with(density) { SWIPE_EDGE_DP.dp.toPx() }
    val screenPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    // Hanya simpan referensi koordinat; positionInWindow dihitung saat geser dimulai, bukan tiap frame gulir.
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    var ignoring by remember { mutableStateOf(false) }
    val c = MvTheme.colors
    val onSwipeNow by rememberUpdatedState(onSwipe)
    var dragging by remember { mutableStateOf(false) }
    var dx by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(
        targetValue = if (dragging) dx else 0f,
        animationSpec = if (dragging || reduce) snap() else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "swipe",
    )
    // Arah mengikuti geseran terakhir (bukan tanda `shown`, yang bisa berbalik sesaat saat pegas kembali).
    val direction = if (dx >= 0f) SwipeDirection.Right else SwipeDirection.Left
    val progress = (abs(shown) / minPx).coerceIn(0f, 1f)
    val offsetPx = sign(shown) * min(maxOffsetPx, abs(shown) * FOLLOW)
    val active = abs(shown) > 0.5f
    val shape = MvTheme.shapes.row

    Box(
        modifier
            // Kartu yang sedang digeser harus di DEPAN saudaranya (kartu di sebelah digambar belakangan di Row/Grid,
            // jadi tanpa ini kartu tetangga menimpa kartu yang bergeser).
            .zIndex(if (active) 1f else 0f)
            .onPlaced { coords[0] = it }
            .pointerInput(edgePx, screenPx) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val originX = coords[0]?.takeIf { it.isAttached }?.positionInWindow()?.x ?: 0f
                        ignoring = isInSwipeEdgeZone(originX + start.x, screenPx, edgePx)
                        dragging = !ignoring
                        dx = 0f
                        armed = false
                    },
                    onDragEnd = {
                        val fire = armed && !ignoring
                        val dir = if (dx >= 0f) SwipeDirection.Right else SwipeDirection.Left
                        dragging = false
                        armed = false
                        if (fire) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSwipeNow(dir)
                        }
                    },
                    onDragCancel = {
                        dragging = false
                        armed = false
                    },
                    onHorizontalDrag = { change, amount ->
                        if (ignoring) return@detectHorizontalDragGestures
                        change.consume()
                        dx += amount
                        val ready = abs(dx) >= minPx
                        if (ready != armed) {
                            armed = ready
                            if (ready) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                )
            },
    ) {
        if (active) {
            val hint = hintFor(direction)
            // Celah yang terbuka ada di sisi awal baris: ikon diam di tepi asal baris, makin jelas selama menggeser.
            Column(
                Modifier
                    .align(if (direction == SwipeDirection.Right) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 6.dp)
                    .width(56.dp)
                    .alpha(((progress - 0.25f) / 0.5f).coerceIn(0f, 1f))
                    .scale(if (reduce) 1f else if (armed) 1.18f else 0.9f + 0.1f * progress),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MvIcon(hintIcon(hint), null, tint = c.accent, size = 22.dp)
                BasicText(stringResource(hintLabel(hint)), style = MvTheme.type.caption.copy(color = c.accent))
            }
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationX = offsetPx
                    val k = if (reduce) 1f else 1f - 0.02f * progress
                    scaleX = k
                    scaleY = k
                }
                .then(
                    if (active) {
                        Modifier
                            // Alas SOLID di bawah rona aksen: tanpa ini kartu tembus pandang dan tetangga/ikon di belakangnya terlihat.
                            .background(c.card, shape)
                            .background(c.accent.copy(alpha = if (armed) 0.16f else 0.1f * progress), shape)
                            .border(BorderStroke(2.dp, c.accent.copy(alpha = 0.15f + 0.85f * progress * progress)), shape)
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
    }
}

private fun hintIcon(hint: SwipeHint) =
    when (hint) {
        SwipeHint.Select -> LibraryIcons.Check
        SwipeHint.Unselect -> MvIcons.Close
        SwipeHint.Offline, SwipeHint.Builtin, SwipeHint.Playing -> LibraryIcons.Ban
        SwipeHint.Queue -> LibraryIcons.ListPlus
        SwipeHint.Like -> MvIcons.Heart
        SwipeHint.Unlike -> LibraryIcons.HeartOff
    }

private fun hintLabel(hint: SwipeHint): Int =
    when (hint) {
        SwipeHint.Select -> R.string.swipe_hint_select
        SwipeHint.Unselect -> R.string.swipe_hint_unselect
        SwipeHint.Offline -> R.string.swipe_hint_offline
        SwipeHint.Builtin -> R.string.swipe_hint_builtin
        SwipeHint.Playing -> R.string.swipe_hint_playing
        SwipeHint.Queue -> R.string.swipe_hint_queue
        SwipeHint.Like -> R.string.swipe_hint_like
        SwipeHint.Unlike -> R.string.swipe_hint_unlike
    }
