package com.musicverse.app.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

private val BarDurations = intArrayOf(900, 1100, 1000)
private const val REST_SCALE = 0.6f

/**
 * Indikator equalizer lagu aktif (legacy `PlayingBars`): tiga batang 3 dp, tinggi 14 dp, naik-turun saat [playing];
 * jeda atau kurangi-gerakan = diam di tinggi sedang (0,6). Dekoratif untuk TalkBack.
 */
@Composable
fun MvPlayingBars(
    playing: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val animate = playing && !MvTheme.motion.reduce
    // Nilai animasi dibaca di fase gambar (Canvas), bukan di komposisi: dulu tiap frame menyusun ulang komponen ini
    // (+ alokasi FloatArray) untuk setiap indikator lagu yang sedang diputar.
    val bars: Array<State<Float>>? =
        if (animate) {
            val transition = rememberInfiniteTransition(label = "playingBars")
            arrayOf(
                transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(BarDurations[0], easing = LinearEasing), RepeatMode.Reverse),
                    label = "barA",
                ),
                transition.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.25f,
                    animationSpec = infiniteRepeatable(tween(BarDurations[1], easing = LinearEasing), RepeatMode.Reverse),
                    label = "barB",
                ),
                transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(BarDurations[2], easing = LinearEasing), RepeatMode.Reverse),
                    label = "barC",
                ),
            )
        } else {
            null
        }
    Canvas(modifier.width(13.dp).height(14.dp).clearAndSetSemantics { }) {
        val barWidth = 3.dp.toPx()
        val gap = 2.dp.toPx()
        for (i in 0 until 3) {
            val h = size.height * (bars?.get(i)?.value ?: REST_SCALE)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}
