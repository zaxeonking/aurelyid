package com.musicverse.shared.playerui

import kotlin.math.roundToInt

/**
 * Aturan murni mode ambient (layar penuh gelap: sampul, jam, baterai, jaringan, volume). Tanpa tipe Android supaya
 * bisa dites di JVM; pembacaan baterai/jaringan/volume sungguhan ada di `androidApp` (`AmbientStatus.kt`).
 */

/** Selang tanpa sentuhan sebelum kontrol (tombol, volume, tombol tutup) memudar lagi. */
const val AMBIENT_CHROME_HIDE_MS: Long = 5_000L

/** Selang penggeseran tipis seluruh isi layar (cegah layar OLED terbakar). */
const val AMBIENT_DRIFT_PERIOD_MS: Long = 60_000L

/** Jarak geser maksimum (dp) pada tiap sumbu. */
const val AMBIENT_DRIFT_DP: Int = 8

/** Hasil baca baterai. [percent] 0..100; [charging] true saat mengisi ATAU sudah penuh di charger. */
data class BatteryReading(
    val percent: Int,
    val charging: Boolean,
    val full: Boolean = false,
)

enum class BatteryTone { Normal, Low, Critical, Charging }

/**
 * Persen dari `EXTRA_LEVEL` / `EXTRA_SCALE`. Android memberi -1 bila tidak diketahui; skala <= 0 atau level < 0 = `null`
 * (UI menyembunyikan baterai, bukan menampilkan angka palsu).
 */
fun batteryPercent(level: Int, scale: Int): Int? {
    if (level < 0 || scale <= 0) return null
    return ((level.toDouble() * 100.0) / scale).roundToInt().coerceIn(0, 100)
}

/** Warna/nada ikon baterai: mengisi mengalahkan semuanya; <= 10 kritis; <= 20 rendah. */
fun batteryTone(percent: Int, charging: Boolean): BatteryTone =
    when {
        charging -> BatteryTone.Charging
        percent <= 10 -> BatteryTone.Critical
        percent <= 20 -> BatteryTone.Low
        else -> BatteryTone.Normal
    }

enum class VolumeLevel { Muted, Low, High }

/** Indeks volume (0..[max]) ke 0..1. [max] <= 0 dianggap 1 supaya tidak membagi nol. */
fun volumeFraction(index: Int, max: Int): Float {
    val m = if (max <= 0) 1 else max
    return (index.toFloat() / m).coerceIn(0f, 1f)
}

/** Posisi jari 0..1 ke indeks volume terdekat (dibulatkan), dikunci 0..[max]. */
fun volumeIndexAt(fraction: Float, max: Int): Int {
    val m = if (max <= 0) 1 else max
    return (fraction.coerceIn(0f, 1f) * m).roundToInt().coerceIn(0, m)
}

/** Bentuk ikon speaker: 0 = bisu, sampai separuh = pelan, di atasnya = keras. */
fun volumeLevel(fraction: Float): VolumeLevel =
    when {
        fraction <= 0f -> VolumeLevel.Muted
        fraction < 0.5f -> VolumeLevel.Low
        else -> VolumeLevel.High
    }

/** Persen bulat untuk pembaca layar ("45 persen"). */
fun volumePercent(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()

/**
 * Jam gaya layar: 12 jam `3:57 PM` (tanpa nol di depan jam) atau 24 jam `15:57`. Format sistem (12/24 jam) dibaca
 * pemanggil; di sini hanya merangkai teks.
 */
fun formatAmbientClock(hour: Int, minute: Int, is24Hour: Boolean): String {
    val h = hour.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59).toString().padStart(2, '0')
    if (is24Hour) return "${h.toString().padStart(2, '0')}:$m"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12:$m ${if (h < 12) "AM" else "PM"}"
}

/** Titik geser (dx, dy dalam dp) untuk menit ke-[tick]; berulang tiap 8 langkah, tidak pernah melebihi [AMBIENT_DRIFT_DP]. */
fun ambientDrift(tick: Long): Pair<Int, Int> {
    val d = AMBIENT_DRIFT_DP
    val steps = listOf(0 to 0, d to 0, d to d, 0 to d, -d to d, -d to 0, -d to -d, 0 to -d)
    return steps[((tick % steps.size) + steps.size).toInt() % steps.size]
}
