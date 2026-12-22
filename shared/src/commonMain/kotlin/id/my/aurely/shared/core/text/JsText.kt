package id.my.aurely.shared.core.text

internal fun Char.isJsWhitespace(): Boolean =
    when (this) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029',
        '\u202F', '\u205F', '\u3000', '\uFEFF',
        -> true
        else -> this in '\u2000'..'\u200A'
    }

internal fun String.trimJs(): String = trim { it.isJsWhitespace() }

internal fun String.trimEndJs(): String = trimEnd { it.isJsWhitespace() }

internal fun String.collapseJsWhitespace(): String {
    val out = StringBuilder(length)
    var inSpace = false
    for (ch in this) {
        if (ch.isJsWhitespace()) {
            if (!inSpace) out.append(' ')
            inSpace = true
        } else {
            inSpace = false
            out.append(ch)
        }
    }
    return out.toString()
}
