package com.musicverse.shared.crossmix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

enum class FadeCurve {
    /** Daya-sama: lagu keluar masih penuh. */
    EqualPower,

    /** Lagu keluar sudah memudar sendiri: volumenya dibiarkan, hanya lagu masuk yang dinaikkan. */
    FollowOutro,

    /** Silk blend: lagu keluar penuh sampai tengah lalu meredup; bas lagu masuk dibuka bertahap. */
    SilkBlend,
}

data class TransitionPlan(
    /** Detik pada lagu keluar saat transisi dimulai. */
    val startS: Double,
    val lengthS: Double,
    val curve: FadeCurve,
    /** Posisi mulai lagu masuk. */
    val incomingStartS: Double,
    val beatMatched: Boolean,
)

object CrossmixPlanner {
    private const val MIN_FADE_S = 2.0
    private const val MAX_FADE_S = 12.0
    private const val TEMPO_TOLERANCE = 0.06

    fun plan(outgoing: TrackAnalysis, incoming: TrackAnalysis?): TransitionPlan {
        val duration = outgoing.durationS
        val tail = duration - outgoing.outroStartS
        val fades = tail >= MIN_FADE_S
        var length = (if (fades) tail else MIN_FADE_S).coerceIn(MIN_FADE_S, MAX_FADE_S).coerceAtMost(duration / 3)
        var start = duration - length
        val a = outgoing.bpm
        val b = incoming?.bpm
        // Setengah/dobel tempo dianggap cocok.
        val matched = a != null && b != null && listOf(0.5, 1.0, 2.0).any { abs(b * it - a) / a <= TEMPO_TOLERANCE }
        if (matched) {
            val beat = 60.0 / a!!
            val count = listOf(16, 8, 4).firstOrNull { it * beat <= length }
            if (count != null) {
                length = count * beat
                val index = floor((duration - length - outgoing.firstBeatS) / beat)
                start = outgoing.firstBeatS + index * beat
            }
        }
        // Lewati intro pelan lagu masuk, paling banyak 8 detik, tepat di ketukan bila ada.
        var offset = incoming?.introEndS?.takeIf { it <= 8.0 } ?: 0.0
        if (matched && offset > 0.0) {
            val beat = 60.0 / b!!
            offset = incoming!!.firstBeatS + ceil((offset - incoming.firstBeatS) / beat).coerceAtLeast(0.0) * beat
        }
        val curve =
            when {
                length >= 4.0 -> FadeCurve.SilkBlend
                fades -> FadeCurve.FollowOutro
                else -> FadeCurve.EqualPower
            }
        return TransitionPlan(start, length, curve, offset, matched)
    }

    /** Low-pass lagu keluar (Hz, 0 = mati) untuk Silk blend: 20 kHz turun ke 1,6 kHz di paruh kedua. */
    fun silkLowPassHz(t: Double): Double = if (t <= 0.5) 0.0 else 20_000.0 * (1_600.0 / 20_000.0).pow(((t - 0.5) * 2).coerceAtMost(1.0).pow(0.8))

    /** High-pass lagu masuk (Hz, 0 = mati): mulai 900 Hz, terbuka penuh pada 40% transisi. */
    fun silkHighPassHz(t: Double): Double {
        val remaining = 1.0 - (t / 0.4).coerceIn(0.0, 1.0)
        return if (remaining <= 0.0) 0.0 else 20.0 * 45.0.pow(remaining.pow(0.35))
    }

    /** Gain (keluar, masuk) pada kemajuan [t] 0..1. */
    fun gains(curve: FadeCurve, t: Double): Pair<Double, Double> {
        val x = t.coerceIn(0.0, 1.0)
        if (curve == FadeCurve.SilkBlend) {
            val out = if (x <= 0.5) 1.0 else cos((x - 0.5) * PI)
            return out to sin((x * 2).coerceAtMost(1.0) * PI / 2)
        }
        val incoming = sin(x * PI / 2)
        val outgoing = when (curve) {
            FadeCurve.EqualPower -> cos(x * PI / 2)
            // Tetap penuh, lalu ditutup pada 15% terakhir supaya tidak terpotong.
            FadeCurve.FollowOutro -> ((1.0 - x) / 0.15).coerceAtMost(1.0)
            FadeCurve.SilkBlend -> error("ditangani di atas")
        }
        return outgoing to incoming
    }
}
