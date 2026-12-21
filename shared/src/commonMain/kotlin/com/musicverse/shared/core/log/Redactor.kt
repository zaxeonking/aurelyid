package com.musicverse.shared.core.log

/**
 * Menyamarkan rahasia di teks log. Prinsip: lebih baik kelebihan menyamarkan daripada membocorkan.
 *
 * Aturan (urutan penting):
 * 1. Kunci API Google (`AIza` + 35 karakter) dan JWT.
 * 2. Setiap URL `http(s)`: userinfo, SEMUA nilai query, dan fragmen disamarkan; skema, host, path, dan NAMA
 *    parameter dipertahankan. Alasan: URL stream bertanda tangan bersifat sementara dan namanya tidak
 *    bisa ditebak, jadi daftar nama parameter tidak cukup [USUL].
 * 3. Header `Authorization` dan `Bearer <token>`.
 * 4. Pasangan `nama=nilai`/`nama: nilai`/JSON untuk nama sensitif (api_key, token, secret, password, dst).
 *
 * Batas yang diketahui: token di dalam PATH URL, atau di teks bebas tanpa pola di atas, tidak terdeteksi.
 * Prosesnya idempoten: `redact(redact(x)) == redact(x)`.
 */
object Redactor {
    const val MASK = "[REDACTED]"

    private val googleApiKey = Regex("""AIza[0-9A-Za-z_-]{35}""")
    private val jwt = Regex("""eyJ[A-Za-z0-9_-]+\.eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*""")
    private val url = Regex("""https?://[^\s"'<>]+""")
    private val userInfo = Regex("""^(https?://)[^/?#@]*@""")
    private val authorization =
        Regex(
            """(?i)\b(authorization)\s*[:=]\s*(?:(?:Bearer|Basic|Digest|Token)\s+)?""" +
                """(?!\[REDACTED\])[^\s,;]+""",
        )
    private val bearer = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val namedSecret =
        Regex(
            """(?i)(["']?\b(?:x-goog-api-key|x-api-key|api[_-]?key|(?:access|refresh|id)[_-]?token|""" +
                """client[_-]?secret|secret|password|passwd|token|signature)["']?\s*[:=]\s*)""" +
                """(?!\[REDACTED\])("[^"]*"|'[^']*'|[^\s,;&}\]"']+)""",
        )

    fun redact(text: String): String {
        var result = googleApiKey.replace(text) { MASK }
        result = jwt.replace(result) { MASK }
        result = url.replace(result) { redactUrl(it.value) }
        result = authorization.replace(result) { it.groupValues[1] + ": " + MASK }
        result = bearer.replace(result) { "Bearer $MASK" }
        result = namedSecret.replace(result) { it.groupValues[1] + MASK }
        return result
    }

    private fun redactUrl(raw: String): String {
        val fragmentStart = raw.indexOf('#')
        val hasFragment = fragmentStart >= 0 && fragmentStart < raw.length - 1
        val withoutFragment = if (fragmentStart >= 0) raw.substring(0, fragmentStart) else raw

        val queryStart = withoutFragment.indexOf('?')
        val base = if (queryStart >= 0) withoutFragment.substring(0, queryStart) else withoutFragment

        return buildString {
            append(userInfo.replace(base) { it.groupValues[1] + MASK + "@" })
            if (queryStart >= 0) {
                append('?')
                append(redactQuery(withoutFragment.substring(queryStart + 1)))
            }
            if (hasFragment) {
                append('#')
                append(MASK)
            }
        }
    }

    private fun redactQuery(query: String): String =
        query
            .split('&')
            .filter { it.isNotEmpty() }
            .joinToString("&") { part ->
                val equalsAt = part.indexOf('=')
                if (equalsAt >= 0) part.substring(0, equalsAt + 1) + MASK else MASK
            }
}
