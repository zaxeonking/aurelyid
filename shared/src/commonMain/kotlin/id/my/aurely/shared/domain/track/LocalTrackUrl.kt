package id.my.aurely.shared.domain.track

const val LOCAL_URL_PREFIX = "local:"

const val LOCAL_KEY_PREFIX = "lc-"

private val LOCAL_ID_PATTERN = Regex("[0-9]{1,18}")

fun isValidLocalId(id: String): Boolean = LOCAL_ID_PATTERN.matches(id)

fun localIdOf(url: String?): String? {
    if (url.isNullOrEmpty() || !url.startsWith(LOCAL_URL_PREFIX)) return null
    val id = url.substring(LOCAL_URL_PREFIX.length)
    return if (isValidLocalId(id)) id else null
}

fun isLocalTrackUrl(url: String?): Boolean = localIdOf(url) != null

fun localUrlFor(id: String): String = "$LOCAL_URL_PREFIX$id"
