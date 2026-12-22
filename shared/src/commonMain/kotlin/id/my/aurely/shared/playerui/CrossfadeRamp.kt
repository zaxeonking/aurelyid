package id.my.aurely.shared.playerui

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

const val GAPLESS_FADE_S: Double = 0.6
const val GAPLESS_TRIGGER_S: Double = 1.0

const val TRACK_END_FADE_S: Double = 8.0

const val CROSSFADE_MIN_REMAINING_S: Double = 0.2

fun trackEndGain(remainingS: Double): Double =
    if (remainingS >= TRACK_END_FADE_S) 1.0 else max(0.0, remainingS / TRACK_END_FADE_S).pow(2)

fun fadeLengthS(
    fadeSetting: Int,
    duration: Double,
): Double = min(if (fadeSetting > 0) fadeSetting.toDouble() else GAPLESS_FADE_S, duration / 3)

fun switchAtRemainingS(
    fadeSetting: Int,
    duration: Double,
): Double = if (fadeSetting > 0) fadeLengthS(fadeSetting, duration) else min(GAPLESS_TRIGGER_S, duration / 3)

fun shouldStartSwitch(
    remainingS: Double,
    fadeSetting: Int,
    duration: Double,
): Boolean = remainingS <= switchAtRemainingS(fadeSetting, duration) && remainingS > CROSSFADE_MIN_REMAINING_S

fun shouldPreload(
    remainingS: Double,
    fadeSetting: Int,
    duration: Double,
    leadS: Double,
): Boolean {
    val at = switchAtRemainingS(fadeSetting, duration)
    return remainingS <= at + leadS && remainingS > CROSSFADE_MIN_REMAINING_S
}

fun crossfadeGains(t: Double): Pair<Double, Double> {
    val x = t.coerceIn(0.0, 1.0)
    return kotlin.math.cos(x * kotlin.math.PI / 2) to kotlin.math.sin(x * kotlin.math.PI / 2)
}

fun fadeProgress(
    remainingS: Double,
    fadeLength: Double,
): Double = if (fadeLength <= 0.0) 1.0 else (1.0 - remainingS / fadeLength).coerceIn(0.0, 1.0)
