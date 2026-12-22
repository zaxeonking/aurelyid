package id.my.aurely.shared.domain.track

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

fun formatDuration(seconds: Double?): String {
    if (seconds == null || seconds.isNaN() || seconds.isInfinite() || seconds < 0) return "0:00"
    val total = seconds.toLong()
    val m = total / 60
    val s = total % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

fun secondsFromMillis(ms: Double?): Int? {
    if (ms == null || ms.isNaN() || ms <= 0.0) return null
    val total = kotlin.math.floor(ms / 1000.0 + 0.5)
    return if (total >= 1.0 && total <= Int.MAX_VALUE) total.toInt() else null
}
