package com.musicverse.app.ui.player

import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.domain.player.PlaybackStatus
import kotlin.math.abs
import kotlin.math.exp

/** Konstanta waktu koreksi jam (detik): makin kecil makin cepat menempel ke posisi pemain, makin kecil makin cepat mengejar posisi audio. */
private const val CLOCK_TAU_S = 0.045

/** Selisih lebih dari ini (detik) = lompatan nyata (seek / ganti lagu): jam langsung ikut, tanpa meluncur. */
private const val CLOCK_SNAP_S = 0.22

/** Batas langkah waktu antar pembacaan (detik), supaya frame yang tertahan lama tidak melempar jam jauh ke depan. */
private const val CLOCK_MAX_DT_S = 0.25

/**
 * Jam lirik yang MENGALIR. Posisi mentah dari pemain bergerak berundak (resolusi buffer audio / tick mesin), dan sapuan
 * yang membacanya langsung tampak patah-patah walau digambar tiap frame. Jam ini:
 *  - memajukan waktu sendiri tiap pembacaan sesuai jam dinding x kecepatan putar (mulus di 60/90/120 Hz), dan
 *  - menarik hasilnya pelan-pelan ke posisi pemain (eksponensial, [CLOCK_TAU_S]) supaya tidak melenceng,
 *  - lompat langsung bila selisihnya besar (seek) atau saat tidak sedang memutar.
 * Aman dipanggil berkali-kali dalam satu frame (baris utama + romanisasi + efek frame).
 */
internal class SmoothLyricClock(
    private val source: () -> Double,
    private val speed: () -> Float,
    private val playing: () -> Boolean,
) {
    private var value = Double.NaN
    private var lastNanos = 0L

    fun read(): Double {
        val raw = source()
        val nowNanos = System.nanoTime()
        if (value.isNaN() || !playing()) {
            value = raw
            lastNanos = nowNanos
            return value
        }
        val dt = ((nowNanos - lastNanos) / 1e9).coerceIn(0.0, CLOCK_MAX_DT_S)
        lastNanos = nowNanos
        if (dt <= 0.0) return value
        val predicted = value + dt * speed().toDouble()
        val err = raw - predicted
        value = if (abs(err) > CLOCK_SNAP_S) raw else predicted + err * (1.0 - exp(-dt / CLOCK_TAU_S))
        return value
    }
}

internal fun smoothLyricClock(host: PlaybackHost): SmoothLyricClock =
    SmoothLyricClock(
        source = { host.livePositionSeconds() },
        speed = { host.speed.speed.value },
        playing = { host.snapshot.value.state.status == PlaybackStatus.Playing },
    )
