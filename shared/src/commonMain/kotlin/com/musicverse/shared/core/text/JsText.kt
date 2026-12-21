package com.musicverse.shared.core.text

/**
 * Spasi menurut `\s` JavaScript, bukan `isWhitespace` Kotlin (beda a.l. pada U+FEFF; lihat `08` M5). Dipakai di
 * tempat legacy memakai `trim()` atau `\s` JS dan hasilnya memengaruhi data tersimpan atau kunci pembanding.
 */
internal fun Char.isJsWhitespace(): Boolean =
    when (this) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029',
        '\u202F', '\u205F', '\u3000', '\uFEFF',
        -> true
        else -> this in '\u2000'..'\u200A'
    }

/** Padanan `String.prototype.trim` JavaScript. */
internal fun String.trimJs(): String = trim { it.isJsWhitespace() }

/** Padanan `String.prototype.trimEnd` JavaScript. */
internal fun String.trimEndJs(): String = trimEnd { it.isJsWhitespace() }

/** Padanan `replace(/\s+/g, ' ')` JavaScript: tiap deret spasi JS menjadi satu spasi biasa (tidak dipangkas). */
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
