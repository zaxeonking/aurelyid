package id.my.aurely.app.ui.player

import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.shared.domain.player.PlaybackStatus
import kotlin.math.abs
import kotlin.math.exp

private const val CLOCK_TAU_S = 0.045

private const val CLOCK_SNAP_S = 0.22

private const val CLOCK_MAX_DT_S = 0.25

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
