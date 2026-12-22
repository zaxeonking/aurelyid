package id.my.aurely.shared.core.text

private const val HEX = "0123456789ABCDEF"

private fun isUriUnreserved(c: Int): Boolean =
    c in 'A'.code..'Z'.code ||
        c in 'a'.code..'z'.code ||
        c in '0'.code..'9'.code ||
        c.toChar() in "-_.!~*'()"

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
