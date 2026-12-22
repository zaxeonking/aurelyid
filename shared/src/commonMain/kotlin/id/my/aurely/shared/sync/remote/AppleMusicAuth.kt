package id.my.aurely.shared.sync.remote

object AppleMusicAuth {
    const val COOKIE_NAME = "media-user-token"

    fun userToken(cookieHeader: String?): String? =
        cookieHeader
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$COOKIE_NAME=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun isLoggedIn(cookieHeader: String?): Boolean = userToken(cookieHeader) != null

    fun sessionOf(cookieHeader: String?): String? = userToken(cookieHeader)?.let { "$COOKIE_NAME=$it" }
}
