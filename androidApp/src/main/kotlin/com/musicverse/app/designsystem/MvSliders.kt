package com.musicverse.app.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

/*
 * Ikon slider (SlidersHorizontal) yang hidup: tiga garis tetap lurus, titik geser (knob) di tiap garis meluncur ke posisi
 * acak, dua kali berturut-turut, lalu kembali ke tempat asal. Dipicu ketukan saja (tidak ada animasi yang berjalan terus).
 * Bentuk diam SAMA dengan `HomeIcons.SlidersHorizontal` (24x24, garis 2, ujung bulat).
 *
 * Tiap baris: garis kiri 3..(gap+d), celah selebar 4, garis kanan (gap+d+4)..21, dan knob tegak setinggi 4 di x = gap+knobOff+d.
 * [d] = pergeseran baris itu; batasnya dijaga supaya garis tidak terbalik (3 <= gap+d dan gap+d+4 <= 21).
 */

private class SliderRow(val y: Float, val gap: Float, val knobOff: Float) {
    val minD get() = 3f - gap
    val maxD get() = 17f - gap
}

private val SLIDER_ROWS =
    listOf(
        SliderRow(y = 4f, gap = 10f, knobOff = 4f),
        SliderRow(y = 12f, gap = 8f, knobOff = 0f),
        SliderRow(y = 20f, gap = 12f, knobOff = 4f),
    )

private const val SLIDER_GAP = 4f
private const val SLIDER_MIN_TRAVEL = 5f

/** Tombol ikon bulat seperti [MvIconButton], tetapi ikonnya [MvSlidersGlyph] yang knob-nya bergeser acak saat diketuk. */
@Composable
fun MvSlidersButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MvTheme.colors.inkMuted,
    boxSize: Dp = MvTheme.dims.touch,
    iconSize: Dp = MvTheme.dims.iconLarge,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    var tick by remember { mutableIntStateOf(0) }
    Box(
        modifier =
            modifier
                .mvPressScale(source, pressedScale = 0.9f)
                .size(boxSize)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true) {
                    tick++
                    onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        MvSlidersGlyph(tick = tick, tint = tint, size = iconSize, contentDescription = contentDescription)
    }
}

/** Ikon slider saja. Naikkan [tick] untuk menjalankan animasi (0 = awal komposisi, tidak bergerak). */
@Composable
fun MvSlidersGlyph(
    tick: Int,
    tint: Color,
    size: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val offsets = remember { List(SLIDER_ROWS.size) { Animatable(0f) } }
    val slideMs = MvTheme.motion.ms(190)
    LaunchedEffect(tick, slideMs) {
        if (tick == 0 || slideMs == 0) {
            offsets.forEach { it.snapTo(0f) }
            return@LaunchedEffect
        }
        coroutineScope {
            SLIDER_ROWS.forEachIndexed { i, row ->
                launch {
                    // Berurutan tipis supaya tiga knob terasa lepas satu sama lain, bukan satu blok.
                    delay(i * 70L)
                    var last = offsets[i].value
                    repeat(2) {
                        var target: Float
                        do {
                            target = row.minD + Random.nextFloat() * (row.maxD - row.minD)
                        } while (abs(target - last) < SLIDER_MIN_TRAVEL)
                        last = target
                        offsets[i].animateTo(target, tween(slideMs, easing = FastOutSlowInEasing))
                    }
                    offsets[i].animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium))
                }
            }
        }
    }
    val semantic =
        if (contentDescription == null) Modifier else Modifier.semantics { this.contentDescription = contentDescription }
    Canvas(modifier.size(size).then(semantic)) {
        val s = this.size.width / 24f
        val stroke = 2f * s
        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
        ) = drawLine(tint, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), strokeWidth = stroke, cap = StrokeCap.Round)
        SLIDER_ROWS.forEachIndexed { i, row ->
            // Dibaca di fase gambar: animasi tidak memicu komposisi ulang.
            val d = offsets[i].value.coerceIn(row.minD, row.maxD)
            val gapStart = row.gap + d
            if (gapStart - 3f > 0.01f) line(3f, row.y, gapStart, row.y)
            if (21f - (gapStart + SLIDER_GAP) > 0.01f) line(gapStart + SLIDER_GAP, row.y, 21f, row.y)
            val knobX = gapStart + row.knobOff
            line(knobX, row.y - 2f, knobX, row.y + 2f)
        }
    }
}
