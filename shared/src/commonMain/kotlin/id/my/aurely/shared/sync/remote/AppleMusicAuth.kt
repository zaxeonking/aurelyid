package id.my.aurely.shared.sync.remote

/**
 * Sesi Apple Music = SATU nilai: cookie `media-user-token` milik `music.apple.com` (dibaca dari WebView setelah masuk).
 * Token pengembang (Bearer) TIDAK disimpan di sini: diambil [id.my.aurely.shared.animatedcover.AppleTokenProvider]
 * dari pemutar web. Jalur tidak resmi (sama seperti YouTube Music): bisa berubah kapan saja dan melanggar ketentuan layanan.
 *
 * Yang disimpan ke `AccountSessionStore` hanya `media-user-token=<nilai>` (bukan seluruh cookie Apple), dan nilainya
 * TIDAK PERNAH dicatat ke log atau [id.my.aurely.shared.core.error.MvError].
 */
object AppleMusicAuth {
    const val COOKIE_NAME = "media-user-token"

    /** Nilai `media-user-token` dari header `Cookie` ("a=1; media-user-token=xyz"); null bila tidak ada / kosong. */
    fun userToken(cookieHeader: String?): String? =
        cookieHeader
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$COOKIE_NAME=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun isLoggedIn(cookieHeader: String?): Boolean = userToken(cookieHeader) != null

    /** Bentuk yang disimpan: hanya cookie token. Null bila [cookieHeader] belum memuatnya. */
    fun sessionOf(cookieHeader: String?): String? = userToken(cookieHeader)?.let { "$COOKIE_NAME=$it" }
}
