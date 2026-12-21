package com.musicverse.app.ui.home

import androidx.compose.ui.unit.Dp
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.SoftBackdrop

private const val GLOW_ALPHA = 0.32f
private val GlowHeight = 280.dp

/**
 * Sapuan warna sampul di puncak Beranda: sampul mini yang direntangkan ([SoftBackdrop], tanpa RenderEffect) lalu
 * memudar ke bawah. Memudar saat digulir ([visible] = false) dan berganti halus saat sampulnya berubah.
 */
@Composable
fun HomeTopGlow(
    coverUrl: String?,
    visible: Boolean,
    modifier: Modifier = Modifier,
    /** Tinggi tambahan untuk area bilah status di atas isi. */
    extraHeight: Dp = 0.dp,
) {
    val motion = MvTheme.motion
    val alpha by animateFloatAsState(
        targetValue = if (visible) GLOW_ALPHA else 0f,
        animationSpec = tween(motion.ms(300), easing = motion.standard),
        label = "homeGlowAlpha",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(GlowHeight + extraHeight)
            .graphicsLayer {
                this.alpha = alpha
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent)), blendMode = BlendMode.DstIn)
            },
    ) {
        Crossfade(coverUrl, animationSpec = tween(motion.ms(600), easing = motion.standard), label = "homeGlowCover") { url ->
            SoftBackdrop(url, Modifier.fillMaxSize())
        }
    }
}
