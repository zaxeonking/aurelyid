package com.musicverse.shared.sync.remote

import com.musicverse.shared.sync.Sha1Hex

internal const val YTM_ORIGIN = "https://music.youtube.com"

/**
 * Header terautentikasi untuk `youtubei` YouTube Music memakai cookie sesi pengguna (cara yang sama dipakai
 * `ytmusicapi`). TIDAK resmi: bisa berubah kapan saja dan melanggar ketentuan layanan; jadikan fitur opsional.
 */
object YoutubeMusicAuth {
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"

    /** Nilai cookie [name] dari header `Cookie` ("a=1; b=2"). */
    fun cookieValue(
        cookieHeader: String,
        name: String,
    ): String? =
        cookieHeader
            .split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() }

    fun isLoggedIn(cookieHeader: String): Boolean = sapisid(cookieHeader) != null

    private fun sapisid(cookieHeader: String): String? =
        cookieValue(cookieHeader, "SAPISID") ?: cookieValue(cookieHeader, "__Secure-3PAPISID")

    /** `SAPISIDHASH <detik>_<sha1("<detik> <SAPISID> <origin>")>`. Null bila cookie belum memuat SAPISID. */
    fun authorization(
        cookieHeader: String,
        nowSeconds: Long,
        sha1: Sha1Hex,
        origin: String = YTM_ORIGIN,
    ): String? {
        val sid = sapisid(cookieHeader) ?: return null
        return "SAPISIDHASH ${nowSeconds}_${sha1.hex("$nowSeconds $sid $origin")}"
    }

    fun headers(
        cookieHeader: String,
        nowSeconds: Long,
        sha1: Sha1Hex,
    ): Map<String, String>? {
        val auth = authorization(cookieHeader, nowSeconds, sha1) ?: return null
        return mapOf(
            "Cookie" to cookieHeader,
            "Authorization" to auth,
            "Origin" to YTM_ORIGIN,
            "X-Goog-AuthUser" to "0",
            "X-Origin" to YTM_ORIGIN,
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json",
        )
    }
}
