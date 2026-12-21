package com.musicverse.app.ui.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.flow.first

/** Lama gulir antar baris dan kurvanya: mulai pelan, mendarat panjang (tidak menyentak di awal). */
internal const val LYRIC_SCROLL_MS = 500
internal val LyricScrollEasing = CubicBezierEasing(0.42f, 0f, 0.16f, 1f)

/** Jeda instrumen sependek ini hanya tarikan napas, tidak diberi titik. */
internal const val LYRIC_GAP_MIN_S = 4.0

private const val LAG_MS_PER_ROW = 20f
private const val LAG_MAX_ROWS = 9

/**
 * Efek susul-menyusul (acuan Mochy): saat daftar bergulir, baris di bawah baris aktif tertahan lalu mengejar dengan
 * pegas teredam kritis; makin jauh barisnya makin lambat. Nilai dibaca di fase layer saja.
 */
@Stable
internal class LyricStagger(count: Int) {
    private val lag = FloatArray(count)
    private val speed = FloatArray(count)
    private var tick by mutableIntStateOf(0)
    private var moving by mutableStateOf(false)
    var anchor = 0

    fun offsetOf(row: Int): Float {
        tick // langganan gambar ulang
        return lag.getOrElse(row) { 0f }
    }

    fun holdBack(row: Int, px: Float) {
        if (row !in lag.indices) return
        lag[row] += px
        tick++
        moving = true
    }

    suspend fun run() {
        while (true) {
            snapshotFlow { moving }.first { it }
            var last = 0L
            var busy = true
            while (busy) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.064f)
                    last = now
                    busy = step(dt)
                    tick++
                }
            }
            moving = false
        }
    }

    private fun step(dt: Float): Boolean {
        var busy = false
        for (i in lag.indices) {
            if (lag[i] == 0f && speed[i] == 0f) continue
            val omega = 1000f / (LAG_MS_PER_ROW * (i - anchor).coerceIn(1, LAG_MAX_ROWS))
            // Solusi eksak pegas kritis: stabil pada panjang frame berapa pun.
            val t = (speed[i] + omega * lag[i]) * dt
            val e = exp(-omega * dt)
            val nextLag = (lag[i] + t) * e
            val nextSpeed = (speed[i] - omega * t) * e
            val done = abs(nextLag) < 0.3f && abs(nextSpeed) < 4f
            lag[i] = if (done) 0f else nextLag
            speed[i] = if (done) 0f else nextSpeed
            if (!done) busy = true
        }
        return busy
    }
}

/** Tiga titik yang menyala bergiliran selama jeda instrumen [start]..[end] (detik lirik). */
@Composable
internal fun LyricInterludeDots(
    start: Double,
    end: Double,
    now: () -> Double,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var time by remember { mutableDoubleStateOf(now()) }
    LaunchedEffect(start, end) {
        while (true) withFrameNanos { time = now() }
    }
    Row(modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(11.dp)
                    .graphicsLayer {
                        val progress = ((time - start) / (end - start)).toFloat().coerceIn(0f, 1f)
                        val fill = (progress * 3f - i).coerceIn(0f, 1f)
                        alpha = 0.3f + 0.7f * fill
                        val s = 0.85f + 0.25f * fill
                        scaleX = s
                        scaleY = s
                    }
                    .background(color, CircleShape),
            )
        }
    }
}
