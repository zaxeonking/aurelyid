package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Volume mesin = [duck] (pengecilan sementara karena fokus audio, `AudioFocusController`) x [fade] (pemudaran sleep
 * timer). Dua sumber itu tidak boleh saling menimpa, jadi keduanya melewati satu pintu ini. Nilai dijepit 0..1.
 * Hanya dipanggil dari thread utama.
 */
class EngineGain(
    private val apply: (Float) -> Unit,
) {
    private var duck = 1f
    private var fade = 1f
    private var muted = false

    /** 0 selama dibisukan (tombol speaker tamu Dengar bareng); duck dan fade tetap tersimpan untuk saat dibunyikan lagi. */
    val current: Float get() = if (muted) 0f else duck * fade

    fun setMuted(value: Boolean) {
        if (muted == value) return
        muted = value
        apply(current)
    }

    fun setDuck(fraction: Float) {
        duck = fraction.coerceIn(0f, 1f)
        apply(current)
    }

    fun setFade(fraction: Float) {
        fade = fraction.coerceIn(0f, 1f)
        apply(current)
    }
}

/** Selang langkah pemudaran (ms). 100 ms cukup halus untuk 30 dtk tanpa membebani thread utama. */
const val GAIN_FADE_STEP_MS: Long = 100L

/**
 * Memudarkan [EngineGain.setFade] dari 1 ke 0 secara linear selama `durationMs` (bentuk kurva legacy `audioEngine`
 * belum terbaca **[?]**). [cancel] mengembalikan volume penuh dan menghentikan pemudaran.
 */
class GainFader(
    private val scope: CoroutineScope,
    private val gain: EngineGain,
    private val clock: Clock,
    private val stepMs: Long = GAIN_FADE_STEP_MS,
) {
    private var job: Job? = null

    fun fadeOut(durationMs: Long) {
        job?.cancel()
        if (durationMs <= 0L) {
            job = null
            gain.setFade(0f)
            return
        }
        val startedAt = clock.nowMs()
        job =
            scope.launch {
                while (true) {
                    val t = ((clock.nowMs() - startedAt).toDouble() / durationMs).coerceIn(0.0, 1.0)
                    gain.setFade((1.0 - t).toFloat())
                    if (t >= 1.0) break
                    delay(stepMs)
                }
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        gain.setFade(1f)
    }
}
