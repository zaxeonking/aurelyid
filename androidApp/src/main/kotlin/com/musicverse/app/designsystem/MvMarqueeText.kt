package com.musicverse.app.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.delay

/**
 * Judul satu baris yang bergeser bila kepanjangan dan [active] (lagu yang sedang diputar / dipilih): diam [holdMs],
 * bergeser pelan sampai ujung teks tepat di tepi kanan, diam lagi [holdMs], lalu kembali ke awal dan diulang.
 * Tidak aktif, muat, atau kurangi-gerakan = teks biasa dengan elipsis.
 */
@Composable
fun MvMarqueeText(
    text: String,
    style: TextStyle,
    active: Boolean,
    modifier: Modifier = Modifier,
    holdMs: Long = 1_500L,
    speedDpPerSec: Float = 40f,
) {
    val reduce = MvTheme.motion.reduce
    val moving = active && !reduce
    var overflowPx by remember { mutableIntStateOf(0) }
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current
    LaunchedEffect(moving, overflowPx, text) {
        offset.snapTo(0f)
        if (!moving || overflowPx <= 0) return@LaunchedEffect
        val ms = (overflowPx / density.density / speedDpPerSec * 1000f).toInt().coerceAtLeast(400)
        while (true) {
            delay(holdMs)
            offset.animateTo(overflowPx.toFloat(), tween(ms, easing = LinearEasing))
            delay(holdMs)
            offset.snapTo(0f)
        }
    }
    Layout(
        content = {
            BasicText(
                text,
                style = style,
                maxLines = 1,
                softWrap = false,
                overflow = if (moving) TextOverflow.Clip else TextOverflow.Ellipsis,
            )
        },
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val m = measurables.first()
        // Bergerak: ukur selebar teks aslinya (tanpa batas), lalu tampilkan jendela selebar ruang yang tersedia.
        val p = if (moving) m.measure(Constraints(maxHeight = constraints.maxHeight)) else m.measure(constraints)
        val w = p.width.coerceAtMost(constraints.maxWidth).coerceAtLeast(constraints.minWidth)
        val over = (p.width - w).coerceAtLeast(0)
        if (over != overflowPx) overflowPx = over
        layout(w, p.height) { p.placeWithLayer(0, 0) { translationX = -offset.value } }
    }
}
