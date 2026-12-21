package com.musicverse.shared.domain.track

/**
 * Padanan `parseDuration` legacy (`utils/formatTime.ts`): "3:05" -> 185, "1:02:03" -> 3723.
 *
 * Teks kosong, bukan angka murni, kurang dari 2 atau lebih dari 3 bagian, atau total 0 -> null.
 * Penyimpangan kecil yang disengaja: total yang melebihi [Int.MAX_VALUE] -> null (legacy memakai Number).
 */
fun parseDurationSeconds(text: String?): Int? {
    if (text.isNullOrEmpty()) return null
    val parts = text.trim().split(':')
    if (parts.size < 2 || parts.size > 3) return null
    var total = 0L
    for (part in parts) {
        if (part.isEmpty() || !part.all { it in '0'..'9' }) return null
        val value = part.toLongOrNull() ?: return null
        total = total * 60 + value
        if (total > Int.MAX_VALUE) return null
    }
    return if (total > 0) total.toInt() else null
}

/** Padanan `formatTime` legacy: 83.4 -> "1:23". Nilai tidak valid -> "0:00". */
fun formatDuration(seconds: Double?): String {
    if (seconds == null || seconds.isNaN() || seconds.isInfinite() || seconds < 0) return "0:00"
    val total = seconds.toLong()
    val m = total / 60
    val s = total % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

/**
 * Padanan `formatDurationMs` lalu `parseDuration` legacy untuk sumber yang memberi durasi dalam milidetik
 * (iTunes `trackTimeMillis`, Deezer `duration` detik x 1000): bulatkan ke detik (setengah naik, seperti `Math.round`).
 * Kosong, <= 0, atau yang membulat ke 0 detik -> null (legacy: teks "" atau "0:00", keduanya menjadi null).
 * Lebih dari [Int.MAX_VALUE] detik -> null (D1).
 */
fun secondsFromMillis(ms: Double?): Int? {
    if (ms == null || ms.isNaN() || ms <= 0.0) return null
    val total = kotlin.math.floor(ms / 1000.0 + 0.5)
    return if (total >= 1.0 && total <= Int.MAX_VALUE) total.toInt() else null
}
