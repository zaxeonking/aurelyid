package com.musicverse.shared.cast

/**
 * Pembaca XML seperlunya untuk UPnP (deskripsi perangkat dan balasan SOAP). Bukan parser XML umum: tanpa
 * namespace sungguhan (awalan diabaikan), tanpa tag bersarang dengan nama sama. Cukup untuk dokumen kecil dari
 * pemutar di jaringan rumah; masukan dibatasi pemanggil (<= 512 KB).
 */
object UpnpXml {
    /** Lolos-kan teks untuk isi elemen/atribut; karakter kontrol yang dilarang XML dibuang. */
    fun escape(text: String): String =
        buildString(text.length + 16) {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
                }
            }
        }

    /** Kebalikan [escape]: lima entitas dasar dan rujukan numerik (`&#65;`, `&#x41;`). Entitas tak dikenal dibiarkan. */
    fun unescape(text: String): String {
        if ('&' !in text) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch != '&') {
                out.append(ch)
                i++
                continue
            }
            val end = text.indexOf(';', i + 1)
            if (end < 0 || end - i > 10) {
                out.append(ch)
                i++
                continue
            }
            val name = text.substring(i + 1, end)
            val replaced: String? =
                when {
                    name == "amp" -> "&"
                    name == "lt" -> "<"
                    name == "gt" -> ">"
                    name == "quot" -> "\""
                    name == "apos" -> "'"
                    name.startsWith("#x") || name.startsWith("#X") -> codePointText(name.substring(2).toIntOrNull(16))
                    name.startsWith("#") -> codePointText(name.substring(1).toIntOrNull())
                    else -> null
                }
            if (replaced == null) {
                out.append(ch)
                i++
            } else {
                out.append(replaced)
                i = end + 1
            }
        }
        return out.toString()
    }

    private fun codePointText(code: Int?): String? =
        if (code != null && code in 1..0xFFFF && code !in 0xD800..0xDFFF) code.toChar().toString() else null

    /** Isi mentah semua elemen `<tag>…</tag>` (awalan namespace diabaikan), urut kemunculan. */
    fun blocks(
        xml: String,
        tag: String,
    ): List<String> {
        val pattern =
            Regex(
                "<(?:[A-Za-z0-9_.-]+:)?" + Regex.escape(tag) + "(?:\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_.-]+:)?" +
                    Regex.escape(tag) + "\\s*>",
                RegexOption.DOT_MATCHES_ALL,
            )
        return pattern.findAll(xml).map { it.groupValues[1] }.toList()
    }

    /** Teks elemen pertama bernama [tag], dipangkas dan sudah di-unescape; null bila tak ada atau kosong. */
    fun text(
        xml: String,
        tag: String,
    ): String? =
        blocks(xml, tag)
            .firstOrNull()
            ?.let { unescape(it.trim()) }
            ?.takeIf { it.isNotEmpty() }
}
