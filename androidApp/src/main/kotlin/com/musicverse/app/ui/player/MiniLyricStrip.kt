package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvTheme
import kotlinx.coroutines.delay

/** Jeda (ms) di awal teks dan setelah ujung teks terlihat, sebelum gulir berikutnya (`MarqueeText.tsx`). */
private const val MARQUEE_PAUSE_MS = 1600L

/** Kecepatan gulir (dp per detik) dan lama kembali ke awal (ms), sama dengan legacy. */
private const val MARQUEE_SPEED_DP_S = 42f
private const val MARQUEE_RETURN_MS = 700

/** Lama strip bergeser mengikuti kata aktif (legacy `duration-300 ease-out`). */
private const val SHIFT_MS = 300

/** Selisih lebar teks vs strip yang dianggap muat (px), sama dengan legacy `overflow <= 1`. */
private const val FIT_SLACK_PX = 1

/**
 * Strip lirik satu baris di kartu mini (`LyricLine.tsx` legacy): WAJIB satu baris, tidak membungkus. Teks biasa
 * menggulir bila kepanjangan; baris berwaktu disapu per kata dan digeser agar kata aktif tetap di tengah.
 * [playing] false: sapuan berhenti di posisi terakhir (dibaca sekali).
 */
@Composable
internal fun MiniLyricStrip(
    lyric: MiniLyric,
    playing: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
) {
    when (lyric) {
        is MiniLyric.Text -> TextStrip(lyric, modifier, fontSize)
        is MiniLyric.Words -> WordStrip(lyric, playing, modifier, fontSize)
    }
}

@Composable
private fun TextStrip(
    lyric: MiniLyric.Text,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val c = MvTheme.colors
    val style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (lyric.dim) c.inkMuted else c.ink).value, fontSize = fontSize, textAlign = TextAlign.Center)
    // Gerak dikurangi: teks terpotong biasa (elipsis), tanpa gulir.
    if (MvTheme.motion.reduce) {
        BasicText(lyric.text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.fillMaxWidth())
        return
    }
    val density = LocalDensity.current.density
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val x = remember { Animatable(0f) }
    LaunchedEffect(lyric.text, boxW, textW) {
        if (boxW == 0 || textW == 0) return@LaunchedEffect
        val overflow = (textW - boxW).toFloat()
        if (overflow <= FIT_SLACK_PX) {
            // Muat: diam di tengah.
            x.snapTo((boxW - textW) / 2f)
            ready = true
            return@LaunchedEffect
        }
        x.snapTo(0f)
        ready = true
        val scrollMs = (overflow / (MARQUEE_SPEED_DP_S * density) * 1000f).toInt().coerceAtLeast(1)
        while (true) {
            delay(MARQUEE_PAUSE_MS)
            x.animateTo(-overflow, tween(scrollMs, easing = LinearEasing))
            delay(MARQUEE_PAUSE_MS)
            x.animateTo(0f, tween(MARQUEE_RETURN_MS, easing = FastOutSlowInEasing))
        }
    }
    Box(modifier.fillMaxWidth().clipToBounds().onSizeChanged { boxW = it.width }) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .onSizeChanged { textW = it.width }
                .graphicsLayer {
                    translationX = x.value
                    alpha = if (ready) 1f else 0f
                },
        ) {
            BasicText(lyric.text, style = style, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun WordStrip(
    lyric: MiniLyric.Words,
    playing: Boolean,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val words = lyric.words
    // Awal tiap kata di teks gabungan (teks kata membawa spasinya sendiri, jadi gabungan = baris utuh).
    val starts = remember(words) { IntArray(words.size).also { var at = 0; words.forEachIndexed { i, w -> it[i] = at; at += w.text.length } } }
    val style = MvTheme.type.bodyMedium.copy(color = c.ink, fontSize = fontSize, textAlign = TextAlign.Start)

    // Kata aktif diberi tahu oleh KaraokeText (dari loop frame-nya); sapuan, zoom-angkat, dan glow digambar di sana.
    var index by remember(lyric) { mutableIntStateOf(0) }
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val layoutHolder = remember { LayoutHolder() }
    val shift = remember { Animatable(0f) }
    LaunchedEffect(index, boxW, textW, words) {
        if (boxW == 0 || textW == 0) return@LaunchedEffect
        val active = index.coerceIn(0, words.lastIndex)
        val overflow = textW - boxW
        val target =
            if (overflow <= FIT_SLACK_PX) {
                (boxW - textW) / 2f
            } else {
                // Kata aktif di tengah, dibatasi supaya tidak melewati ujung teks (legacy `recalc`).
                val layout = layoutHolder.layout
                if (layout == null) {
                    0f
                } else {
                    val len = layout.layoutInput.text.length
                    val left = layout.getHorizontalPosition(starts[active].coerceAtMost(len), true)
                    val right = layout.getHorizontalPosition((starts[active] + words[active].text.length).coerceAtMost(len), true)
                    (boxW / 2f - (left + right) / 2f).coerceIn(-overflow.toFloat(), 0f)
                }
            }
        // Komponen dipasang ulang tiap baris: posisi awal langsung tanpa animasi mundur.
        if (!ready || reduce) shift.snapTo(target) else shift.animateTo(target, tween(SHIFT_MS, easing = EaseOut))
        ready = true
    }

    // Dipotong hanya di kiri/kanan (untuk geser): glow di belakang/bawah teks boleh meluap ke atas dan bawah strip.
    Box(modifier.fillMaxWidth().clipSides().onSizeChanged { boxW = it.width }) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .onSizeChanged { textW = it.width }
                .graphicsLayer {
                    translationX = shift.value
                    alpha = if (ready) 1f else 0f
                },
        ) {
            KaraokeText(
                words = words,
                now = lyric.now,
                playing = playing,
                style = style,
                rest = c.ink.copy(alpha = 0.45f),
                lit = c.ink,
                glow = c.accent,
                singleLine = true,
                onActive = { index = it },
                onTextLayout = { layoutHolder.layout = it },
            )
        }
    }
}

/** Memotong hanya sisi kiri dan kanan; atas/bawah dibiarkan meluap (untuk glow dan kata yang terangkat). */
private fun Modifier.clipSides(): Modifier =
    drawWithContent {
        clipRect(left = 0f, top = -size.height * 2f, right = size.width, bottom = size.height * 3f) {
            this@drawWithContent.drawContent()
        }
    }

/** Menyimpan hasil tata letak teks terakhir tanpa memicu komposisi ulang. */
private class LayoutHolder {
    var layout: TextLayoutResult? = null
}
