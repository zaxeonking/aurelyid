package id.my.aurely.shared.share

const val SHARE_WEB_BASE: String = "https://aurely.my.id"

enum class ShareMode(
    val prefix: Char,
) {
    Anonymous('a'),

    Account('u'),
    ;

    companion object {
        fun fromCode(code: String): ShareMode? = entries.firstOrNull { it.prefix == code.firstOrNull() }
    }
}

const val SHARE_CODE_LENGTH: Int = 10

private const val CODE_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"

fun newShareCode(
    mode: ShareMode,
    random: kotlin.random.Random,
): String = buildString(SHARE_CODE_LENGTH) {
    append(mode.prefix)
    repeat(SHARE_CODE_LENGTH - 1) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
}

fun isValidShareCode(code: String): Boolean =
    code.length == SHARE_CODE_LENGTH && ShareMode.fromCode(code) != null && code.drop(1).all { it in CODE_ALPHABET }

fun shareWebUrl(code: String): String = "$SHARE_WEB_BASE/p/$code"

fun shareAppLink(code: String): String = "aurely://p/$code"

fun parseShareLink(raw: String): String? {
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
    if (parts.size != 2 || !parts[0].equals("p", ignoreCase = true)) return null
    val code = parts[1].lowercase()
    return code.takeIf { isValidShareCode(it) }
}
