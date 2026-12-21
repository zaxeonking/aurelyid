package com.musicverse.app.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import kotlin.math.abs

/**
 * Pemuatan tiga titik ala Bloub (frame titik pada video siklus bloub): tiga titik tinta, satu yang "aktif" bergerak
 * bolak-balik kiri-kanan; yang aktif penuh + besar, sisanya abu-abu + kecil.
 *
 * Murah dibanding kerangka: SATU animasi untuk seluruh indikator, nilainya hanya dibaca di tahap gambar, jadi tidak ada
 * komposisi ulang per frame. Kurangi-gerakan = tiga titik diam. Ukuran/penempatan sama dengan versi gelombang lama.
 */
@Composable
fun MvLoadingDots(
    modifier: Modifier = Modifier,
    dot: Dp = 8.dp,
    gap: Dp = 8.dp,
    /** Warna titik; bawaan tinta tema. [MvSpinner] meneruskan warna tombol/ikon pemanggilnya. */
    color: Color = Color.Unspecified,
) {
    val ink = if (color == Color.Unspecified) MvTheme.colors.ink else color
    val reduce = MvTheme.motion.reduce
    val phase: State<Float>? =
        if (reduce) {
            null
        } else {
            rememberInfiniteTransition(label = "dots").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(DOTS_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "dotsPhase",
            )
        }
    val label = stringResource(R.string.search_loading)
    Canvas(
        modifier
            .size(width = dot * 3 + gap * 2, height = dot)
            .semantics { contentDescription = label },
    ) {
        val d = dot.toPx()
        val step = d + gap.toPx()
        val t = phase?.value ?: 0.25f
        // Posisi titik aktif memantul 0 -> 2 -> 0 (segitiga), diperhalus dengan smoothstep.
        val tri = if (t < 0.5f) t * 2f else (1f - t) * 2f
        val pos = tri * tri * (3f - 2f * tri) * 2f
        for (i in 0 until 3) {
            val act = if (phase == null) (if (i == 1) 1f else 0f) else (1f - abs(pos - i)).coerceIn(0f, 1f)
            val scale = 0.72f + 0.28f * act
            drawCircle(
                color = ink,
                radius = d / 2f * scale,
                center = Offset(d / 2f + i * step, size.height / 2f),
                alpha = 0.35f + 0.65f * act,
            )
        }
    }
}

/** [MvLoadingDots] di tengah baris selebar layar dengan tinggi tetap [height], untuk mengganti blok kerangka. */
@Composable
fun MvLoadingDotsBlock(
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
) {
    Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) { MvLoadingDots() }
}

private const val DOTS_MS = 1200
