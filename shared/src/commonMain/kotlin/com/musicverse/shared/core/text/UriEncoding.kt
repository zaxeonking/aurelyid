package com.musicverse.shared.core.text

private const val HEX = "0123456789ABCDEF"

private fun isUriUnreserved(c: Int): Boolean =
    c in 'A'.code..'Z'.code ||
        c in 'a'.code..'z'.code ||
        c in '0'.code..'9'.code ||
        c.toChar() in "-_.!~*'()"

/**
 * Padanan `encodeURIComponent` JavaScript: UTF-8, heksadesimal huruf besar, tidak disandikan: `A-Za-z0-9 -_.!~*'()`.
 * Satu-satunya beda: surrogat tunggal (rusak) diganti `?` lalu menjadi `%3F`, sedangkan JS melempar `URIError`.
 */
internal fun encodeUriComponent(text: String): String {
    val out = StringBuilder(text.length)
    for (byte in text.encodeToByteArray()) {
        val c = byte.toInt() and 0xFF
        if (isUriUnreserved(c)) {
            out.append(c.toChar())
        } else {
            out.append('%').append(HEX[c shr 4]).append(HEX[c and 0x0F])
        }
    }
    return out.toString()
}
