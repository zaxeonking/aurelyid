package id.my.aurely.shared.together

import id.my.aurely.shared.share.SHARE_WEB_BASE

fun togetherJoinUrl(code: String): String = "$SHARE_WEB_BASE/t/${code.lowercase()}"

fun parseTogetherLink(raw: String): String? {
    var text = raw.trim()
    text.indexOf('#').takeIf { it >= 0 }?.let { text = text.substring(0, it) }
    text.indexOf('?').takeIf { it >= 0 }?.let { text = text.substring(0, it) }
    text = text.trimEnd('/')
    val path =
        when {
            text.startsWith("aurely://", ignoreCase = true) -> text.substring("aurely://".length)
            text.startsWith("aurely://", ignoreCase = true) -> text.substring("aurely://".length)
            text.startsWith("$SHARE_WEB_BASE/", ignoreCase = true) -> text.substring(SHARE_WEB_BASE.length + 1)
            text.startsWith("/") -> text.substring(1)
            else -> return null
        }
    val parts = path.split('/')
    if (parts.size != 2 || !parts[0].equals("t", ignoreCase = true)) return null
    return normalizeRoomCode(parts[1])
}
