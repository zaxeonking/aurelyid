package com.musicverse.shared.theme

private const val CODE_PREFIX = "MVT1."
private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

/** Base64 URL-safe tanpa padding (sama dengan `btoa` + penggantian karakter di legacy). */
internal fun base64UrlEncode(bytes: ByteArray): String {
    val sb = StringBuilder()
    var i = 0
    while (i < bytes.size) {
        val b0 = bytes[i].toInt() and 255
        val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 255 else -1
        val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 255 else -1
        sb.append(B64[b0 shr 2])
        sb.append(B64[((b0 and 3) shl 4) or (if (b1 < 0) 0 else b1 shr 4)])
        if (b1 >= 0) sb.append(B64[((b1 and 15) shl 2) or (if (b2 < 0) 0 else b2 shr 6)])
        if (b2 >= 0) sb.append(B64[b2 and 63])
        i += 3
    }
    return sb.toString()
}

/** Null bila bukan base64 sah. Menerima alfabet URL-safe maupun standar, dengan atau tanpa padding. */
internal fun base64UrlDecode(text: String): ByteArray? {
    val clean = text.trimEnd('=').replace('+', '-').replace('/', '_')
    if (clean.length % 4 == 1) return null
    val out = ArrayList<Byte>(clean.length * 3 / 4)
    var acc = 0
    var bits = 0
    for (ch in clean) {
        val v = B64.indexOf(ch)
        if (v < 0) return null
        acc = (acc shl 6) or v
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.add(((acc shr bits) and 255).toByte())
        }
    }
    return out.toByteArray()
}

/** Kode tema "MVT1.…" (format sama dengan legacy, jadi kode dari aplikasi web/lama tetap bisa dipakai). */
fun encodeTheme(s: ThemeState): String {
    val json =
        MiniJson.stringify(
            linkedMapOf(
                "m" to s.mode.id,
                "p" to s.preset,
                "a" to s.customAccent,
                "d" to s.customBgDark,
                "l" to s.customBgLight,
                "r" to s.radius.id,
                "y" to s.dynamicAccent,
                "g" to s.glow,
                "v" to s.glowLevel.id,
                "s" to s.surface.id,
                "t" to s.textScale.id,
            ),
        )
    return CODE_PREFIX + base64UrlEncode(json.encodeToByteArray())
}

/** Kode tema -> state; null bila bukan kode tema yang sah. */
fun decodeTheme(code: String): ThemeState? {
    val text = code.trim()
    if (!text.startsWith(CODE_PREFIX) || text.length > 2048) return null
    val bytes = base64UrlDecode(text.removePrefix(CODE_PREFIX)) ?: return null
    val v = MiniJson.parse(bytes.decodeToString()) as? Map<*, *> ?: return null
    return ThemeState.fromRaw(
        mapOf(
            "mode" to v["m"],
            "preset" to v["p"],
            "customAccent" to v["a"],
            "customBgDark" to v["d"],
            "customBgLight" to v["l"],
            "radius" to v["r"],
            "dynamicAccent" to v["y"],
            "glow" to v["g"],
            "glowLevel" to v["v"],
            "surface" to v["s"],
            "textScale" to v["t"],
        ),
    )
}

/**
 * JSON secukupnya (objek, larik, string, boolean, angka, null) tanpa pustaka: kode tema datang dari clipboard, jadi
 * kedalaman dibatasi dan semua kegagalan menghasilkan null, bukan pengecualian.
 */
internal object MiniJson {
    private const val MAX_DEPTH = 8

    fun parse(text: String): Any? {
        val p = Parser(text)
        return try {
            p.ws()
            val v = p.value(0)
            p.ws()
            if (p.atEnd()) v else null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun stringify(v: Any?): String =
        when (v) {
            null -> "null"
            is String -> quote(v)
            is Boolean -> v.toString()
            is Number -> v.toString()
            is Map<*, *> -> v.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + stringify(it.value) }
            is List<*> -> v.joinToString(",", "[", "]") { stringify(it) }
            else -> quote(v.toString())
        }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) {
            when {
                ch == '"' -> sb.append("\\\"")
                ch == '\\' -> sb.append("\\\\")
                ch == '\n' -> sb.append("\\n")
                ch == '\r' -> sb.append("\\r")
                ch == '\t' -> sb.append("\\t")
                ch.code < 0x20 -> sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                else -> sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun atEnd() = i >= s.length

        fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        private fun fail(): Nothing = throw IllegalArgumentException("json")

        fun value(depth: Int): Any? {
            if (depth > MAX_DEPTH || atEnd()) fail()
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else fail()
            }
        }

        private fun lit(
            word: String,
            v: Any?,
        ): Any? {
            if (!s.startsWith(word, i)) fail()
            i += word.length
            return v
        }

        private fun num(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDoubleOrNull() ?: fail()
        }

        private fun str(): String {
            i++ // "
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail()
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (atEnd()) fail()
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail()
                                sb.append((s.substring(i, i + 4).toIntOrNull(16) ?: fail()).toChar())
                                i += 4
                            }
                            else -> fail()
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            i++ // [
            val out = ArrayList<Any?>()
            ws()
            if (!atEnd() && s[i] == ']') {
                i++
                return out
            }
            while (true) {
                ws()
                out.add(value(depth + 1))
                ws()
                if (atEnd()) fail()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> fail()
                }
            }
        }

        private fun obj(depth: Int): Map<String, Any?> {
            i++ // {
            val out = LinkedHashMap<String, Any?>()
            ws()
            if (!atEnd() && s[i] == '}') {
                i++
                return out
            }
            while (true) {
                ws()
                if (atEnd() || s[i] != '"') fail()
                val key = str()
                ws()
                if (atEnd() || s[i++] != ':') fail()
                ws()
                out[key] = value(depth + 1)
                ws()
                if (atEnd()) fail()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> fail()
                }
            }
        }
    }
}
