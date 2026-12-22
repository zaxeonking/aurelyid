package id.my.aurely.shared.domain.player.service

enum class NotificationExtra(
    val storedName: String,
) {
    Repeat("repeat"),

    Like("like"),

    Shuffle("shuffle"),
}

const val NOTIFICATION_EXTRAS_KEY: String = "aurely:notification-extras:v1"

val DEFAULT_NOTIFICATION_EXTRAS: List<NotificationExtra> = listOf(NotificationExtra.Like, NotificationExtra.Shuffle)

const val MAX_NOTIFICATION_EXTRAS: Int = 2

fun normalizeExtras(extras: Iterable<NotificationExtra>): List<NotificationExtra> =
    extras.distinct().take(MAX_NOTIFICATION_EXTRAS)

fun toggledExtras(
    current: List<NotificationExtra>,
    extra: NotificationExtra,
    enabled: Boolean,
): List<NotificationExtra>? {
    val base = normalizeExtras(current)
    return when {
        !enabled -> base - extra
        extra in base -> base
        base.size >= MAX_NOTIFICATION_EXTRAS -> null
        else -> base + extra
    }
}

fun extrasText(extras: List<NotificationExtra>): String =
    normalizeExtras(extras).joinToString(separator = ",", prefix = "{\"extras\":[", postfix = "]}") { "\"${it.storedName}\"" }

fun readExtras(raw: String?): List<NotificationExtra> {
    if (raw == null) return DEFAULT_NOTIFICATION_EXTRAS
    if (raw.isBlank()) return emptyList()
    val body = raw.substringAfter('[', "").substringBefore(']', "")
    val names = Regex("\"([a-z]+)\"").findAll(body).map { it.groupValues[1] }
    return normalizeExtras(names.mapNotNull { n -> NotificationExtra.entries.firstOrNull { it.storedName == n } }.toList())
}
