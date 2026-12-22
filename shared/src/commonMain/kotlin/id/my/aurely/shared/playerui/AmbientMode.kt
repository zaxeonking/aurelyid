package id.my.aurely.shared.playerui

import kotlin.math.roundToInt

const val AMBIENT_CHROME_HIDE_MS: Long = 5_000L

const val AMBIENT_DRIFT_PERIOD_MS: Long = 60_000L

const val AMBIENT_DRIFT_DP: Int = 8

data class BatteryReading(
    val percent: Int,
    val charging: Boolean,
    val full: Boolean = false,
)

enum class BatteryTone { Normal, Low, Critical, Charging }

fun batteryPercent(level: Int, scale: Int): Int? {
    if (level < 0 || scale <= 0) return null
    return ((level.toDouble() * 100.0) / scale).roundToInt().coerceIn(0, 100)
}

fun batteryTone(percent: Int, charging: Boolean): BatteryTone =
    when {
        charging -> BatteryTone.Charging
        percent <= 10 -> BatteryTone.Critical
        percent <= 20 -> BatteryTone.Low
        else -> BatteryTone.Normal
    }

enum class VolumeLevel { Muted, Low, High }

fun volumeFraction(index: Int, max: Int): Float {
    val m = if (max <= 0) 1 else max
    return (index.toFloat() / m).coerceIn(0f, 1f)
}

fun volumeIndexAt(fraction: Float, max: Int): Int {
    val m = if (max <= 0) 1 else max
    return (fraction.coerceIn(0f, 1f) * m).roundToInt().coerceIn(0, m)
}

fun volumeLevel(fraction: Float): VolumeLevel =
    when {
        fraction <= 0f -> VolumeLevel.Muted
        fraction < 0.5f -> VolumeLevel.Low
        else -> VolumeLevel.High
    }

fun volumePercent(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()

fun formatAmbientClock(hour: Int, minute: Int, is24Hour: Boolean): String {
    val h = hour.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59).toString().padStart(2, '0')
    if (is24Hour) return "${h.toString().padStart(2, '0')}:$m"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12:$m ${if (h < 12) "AM" else "PM"}"
}

fun ambientDrift(tick: Long): Pair<Int, Int> {
    val d = AMBIENT_DRIFT_DP
    val steps = listOf(0 to 0, d to 0, d to d, 0 to d, -d to d, -d to 0, -d to -d, 0 to -d)
    return steps[((tick % steps.size) + steps.size).toInt() % steps.size]
}
