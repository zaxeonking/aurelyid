package com.musicverse.app.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Jumlah lembar bawah yang terbuka (latar mengecil) dan bilah atas lain yang menahan judul ringkas. */
object MvChromeCounters {
    var sheets by mutableIntStateOf(0)
    var titleBlockers by mutableIntStateOf(0)

    /** 0..1, diisi `MvOverlayHost`: kehadiran sheet teratas (masuk/keluar + seretan jari). Menggerakkan efek card stack halaman. */
    var sheetProgress by mutableFloatStateOf(0f)
}

@Composable
fun MvRecedeWhile(open: Boolean) {
    if (open) {
        DisposableEffect(Unit) {
            MvChromeCounters.sheets++
            onDispose { MvChromeCounters.sheets-- }
        }
    }
}

@Composable
fun MvBlockCompactTitle() {
    DisposableEffect(Unit) {
        MvChromeCounters.titleBlockers++
        onDispose { MvChromeCounters.titleBlockers-- }
    }
}

/**
 * Card stack (gaya iOS): halaman di belakang sheet mengecil 8%, turun sedikit dari tepi atas, dan sudutnya membulat.
 * Besarnya MENGIKUTI posisi sheet dan jari ([MvChromeCounters.sheetProgress]); lembar lain (mis. antrean) memakai
 * penghitung [MvChromeCounters.sheets] dengan pegas.
 */
@Composable
fun Modifier.mvRecede(): Modifier {
    val reduce = MvTheme.motion.reduce
    val open = MvChromeCounters.sheets > 0 && !reduce
    val p = animateFloatAsState(if (open) 1f else 0f, MochyMotion.sheet(), label = "recede")
    return graphicsLayer {
        val driven = if (reduce) 0f else MvChromeCounters.sheetProgress.coerceIn(0f, 1f)
        val t = maxOf(p.value, driven)
        val s = 1f - 0.08f * t
        scaleX = s
        scaleY = s
        if (t > 0.001f) {
            transformOrigin = TransformOrigin(0.5f, 0f)
            translationY = 10.dp.toPx() * t
            clip = true
            shape = RoundedCornerShape((28.dp * t))
        }
    }
}

/** Judul ringkas yang muncul saat judul besar halaman tergulir keluar (pegas `MochyMotion.Header`). */
@Composable
fun MvCompactTitle(title: String?, scrolled: Boolean, modifier: Modifier = Modifier) {
    val show = title != null && scrolled && MvChromeCounters.titleBlockers == 0
    val p = animateFloatAsState(if (show) 1f else 0f, MochyMotion.header(), label = "compactTitle")
    if (title == null || (!show && p.value < 0.01f)) return
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = p.value.coerceIn(0f, 1f) }
            .background(MvTheme.colors.bg)
            .statusBarsPadding()
            .height(48.dp)
            .padding(horizontal = MvTheme.dims.gutter),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            title,
            style = MvTheme.type.sectionTitle.copy(color = MvTheme.colors.ink),
            maxLines = 1,
            modifier =
                Modifier.graphicsLayer {
                    val s = 1.3f - 0.3f * p.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0f, 0.5f)
                },
        )
    }
}
