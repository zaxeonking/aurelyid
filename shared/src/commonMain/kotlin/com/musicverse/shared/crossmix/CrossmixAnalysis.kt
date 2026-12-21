package com.musicverse.shared.crossmix

import kotlin.math.max
import kotlin.math.roundToInt

/** Hasil analisis satu lagu. [bpm] null = ketukan tidak cukup jelas. */
data class TrackAnalysis(
    val durationS: Double,
    val bpm: Double?,
    val firstBeatS: Double,
    /** Awal bagian isi (setelah intro pelan). */
    val introEndS: Double,
    /** Awal ekor lagu (energi turun dan tidak naik lagi). */
    val outroStartS: Double,
)

object CrossmixAnalysis {
    private const val MIN_BPM = 70.0
    private const val MAX_BPM = 180.0
    private const val MIN_CONFIDENCE = 0.15
    private const val LOUD_RATIO = 0.6f

    /** [envelope] = RMS seluruh lagu, satu nilai tiap [hopS] detik (disarankan 0.01). */
    fun analyze(envelope: FloatArray, hopS: Double): TrackAnalysis {
        val duration = envelope.size * hopS
        if (envelope.isEmpty()) return TrackAnalysis(0.0, null, 0.0, 0.0, 0.0)

        // Rata-rata bergerak 1 detik untuk bentuk lagu.
        val window = max(1, (1.0 / hopS).roundToInt())
        val sums = DoubleArray(envelope.size + 1)
        for (i in envelope.indices) sums[i + 1] = sums[i] + envelope[i]
        val smooth = FloatArray(envelope.size) {
            val from = max(0, it - window / 2)
            val to = minOf(envelope.size, it + window / 2 + 1)
            ((sums[to] - sums[from]) / (to - from)).toFloat()
        }
        val loud = smooth.sortedArray()[smooth.size / 2] * LOUD_RATIO
        val first = smooth.indexOfFirst { it >= loud }.coerceAtLeast(0)
        val last = smooth.indexOfLast { it >= loud }.coerceAtLeast(0)

        // Onset = kenaikan energi; tempo = autokorelasinya.
        val onset = FloatArray(envelope.size) { if (it == 0) 0f else max(0f, envelope[it] - envelope[it - 1]) }
        val power = onset.sumOf { (it * it).toDouble() }
        val minLag = max(1, (60.0 / MAX_BPM / hopS).toInt())
        val maxLag = minOf(onset.size - 2, (60.0 / MIN_BPM / hopS).toInt() + 1)

        fun score(lag: Int): Double {
            var s = 0.0
            for (i in lag until onset.size) {
                // Toleransi satu hop: periode ketukan jarang bulat.
                s += onset[i] * maxOf(onset[i - lag], 0.5f * onset[i - lag + 1], if (i > lag) 0.5f * onset[i - lag - 1] else 0f)
            }
            return s
        }
        val best = if (power > 0 && maxLag > minLag) (minLag..maxLag).maxByOrNull { score(it) } else null
        if (best == null || score(best) / power < MIN_CONFIDENCE) {
            return TrackAnalysis(duration, null, 0.0, first * hopS, (last + 1) * hopS)
        }
        // Perhalus periode: ukur pada jarak banyak ketukan.
        val beats = minOf(16, (onset.size - 2) / best / 2).coerceAtLeast(1)
        val period = (best * beats - beats..best * beats + beats)
            .filter { it in 1 until onset.size - 1 }
            .maxByOrNull { score(it) }
            ?.let { it.toDouble() / beats } ?: best.toDouble()
        val phase = (0 until period.roundToInt()).maxByOrNull { start ->
            var s = 0.0
            var x = start.toDouble()
            while (x.roundToInt() < onset.size) {
                s += onset[x.roundToInt()]
                x += period
            }
            s
        } ?: 0
        return TrackAnalysis(duration, 60.0 / (period * hopS), phase * hopS, first * hopS, (last + 1) * hopS)
    }
}
