package com.musicverse.shared.navigation

/**
 * Pembaca jalur/tautan menjadi [AppRoute]. Murni (tanpa `Uri` Android) supaya bisa dites di JVM.
 *
 * Diterima: `/library`, `library`, `/search?view=mood&id=x`, `/my/my-liked`, `musicverse://library`,
 * `musicverse:///settings/theme`. Jalur tak dikenal = `null` (legacy memetakan `*` ke Beranda; pemanggil memilih
 * lewat [RouteCodec.parseOrHome]).
 */
object RouteCodec {
    const val SCHEME = "aurely"

    /** Skema lama, tetap diterima (pintasan, notifikasi, tautan yang sudah tersebar). */
    const val LEGACY_SCHEME = "musicverse"

    fun parse(raw: String): AppRoute? {
        var text = raw.trim()
        text.indexOf('#').takeIf { it >= 0 }?.let { text = text.substring(0, it) }
        text = stripScheme(text) ?: return null
        val query: String
        val pathPart: String
        val q = text.indexOf('?')
        if (q >= 0) {
            pathPart = text.substring(0, q)
            query = text.substring(q + 1)
        } else {
            pathPart = text
            query = ""
        }
        val segments = pathPart.split('/').filter { it.isNotEmpty() }
        return routeOf(segments, parseQuery(query))
    }

    fun parseOrHome(raw: String): AppRoute = parse(raw) ?: AppRoute.Home

    private fun stripScheme(text: String): String? {
        val colon = text.indexOf(':')
        // Hanya skema musicverse yang dikenal; "https://..." dan skema lain ditolak (bukan tugas aplikasi ini).
        if (colon > 0 && !text.startsWith("/") && !text.substring(0, colon).contains('/')) {
            val scheme = text.substring(0, colon).lowercase()
            if (scheme != SCHEME && scheme != LEGACY_SCHEME) return null
            return text.substring(colon + 1)
        }
        return text
    }

    private fun routeOf(
        segments: List<String>,
        query: Map<String, String>,
    ): AppRoute? {
        if (segments.isEmpty()) return AppRoute.Home
        val head = segments[0].lowercase()
        val second = segments.getOrNull(1)?.lowercase()
        return when {
            head == "search" && segments.size == 1 -> {
                val view = SearchView.fromKey(query["view"])
                AppRoute.Search(view, if (view == null) null else query["id"]?.takeIf { it.isNotEmpty() })
            }
            head == "library" && segments.size == 1 -> AppRoute.Library
            head == "downloads" && segments.size == 1 -> AppRoute.Downloads
            head == "browse" && segments.size == 1 -> AppRoute.Browse
            head == "together" && segments.size == 1 -> AppRoute.Together
            head == "podcasts" && segments.size == 1 -> AppRoute.Podcasts
            head == "history" && segments.size == 1 -> AppRoute.History
            head == "history" && second == "recap" && segments.size == 2 -> AppRoute.Recap
            head == "settings" && segments.size == 1 -> AppRoute.Settings()
            head == "settings" && segments.size == 2 ->
                SettingsSection.fromKey(second)?.let { AppRoute.Settings(it) }
            head == "remote" && segments.size == 2 ->
                com.musicverse.shared.sync.SyncProvider.fromKey(second.orEmpty())?.let { AppRoute.RemoteLibrary(it) }
            head == "my" && segments.size == 2 -> decodeUriComponent(segments[1])?.takeIf { it.isNotEmpty() }
                ?.let { AppRoute.MyPlaylist(it) }
            // Tautan bagikan: `musicverse://p/<kode>`. Kode rusak = null (jatuh ke Beranda), bukan layar impor kosong.
            head == "p" && segments.size == 2 ->
                segments[1].lowercase().takeIf { com.musicverse.shared.share.isValidShareCode(it) }
                    ?.let { AppRoute.ImportShare(it) }
            else -> null
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = decodeUriComponent(if (eq < 0) pair else pair.substring(0, eq), plusIsSpace = true) ?: continue
            val value =
                if (eq < 0) "" else decodeUriComponent(pair.substring(eq + 1), plusIsSpace = true) ?: continue
            if (key !in out) out[key] = value
        }
        return out
    }
}

/**
 * Padanan `decodeURIComponent` (UTF-8). `null` bila ada `%` tak lengkap/bukan heksadesimal atau urutan UTF-8 rusak
 * (JS melempar `URIError`). [plusIsSpace] untuk nilai query.
 */
internal fun decodeUriComponent(
    text: String,
    plusIsSpace: Boolean = false,
): String? {
    if (text.indexOf('%') < 0 && !(plusIsSpace && text.indexOf('+') >= 0)) return text
    val out = StringBuilder(text.length)
    val pending = ArrayList<Byte>()

    // Melempar CharacterCodingException bila byte terkumpul bukan UTF-8 sah (ditangkap di bawah).
    fun flush() {
        if (pending.isEmpty()) return
        out.append(pending.toByteArray().decodeToString(throwOnInvalidSequence = true))
        pending.clear()
    }

    var i = 0
    try {
        while (i < text.length) {
            val c = text[i]
            if (c == '%') {
                if (i + 2 >= text.length) return null
                val hi = hexValue(text[i + 1])
                val lo = hexValue(text[i + 2])
                if (hi < 0 || lo < 0) return null
                pending.add(((hi shl 4) or lo).toByte())
                i += 3
            } else {
                flush()
                out.append(if (c == '+' && plusIsSpace) ' ' else c)
                i++
            }
        }
        flush()
    } catch (_: CharacterCodingException) {
        return null
    }
    return out.toString()
}

private fun hexValue(c: Char): Int =
    when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
