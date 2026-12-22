package id.my.aurely.shared.sync

import android.webkit.CookieManager
import java.security.MessageDigest

class AndroidSha1Hex : Sha1Hex {
    override fun hex(input: String): String =
        MessageDigest
            .getInstance("SHA-1")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

class WebLogin(
    val provider: SyncProvider,
    val loginUrl: String,
    val cookieUrl: String,
    private val marker: String,
) {
    fun readCookie(): String? = CookieManager.getInstance().getCookie(cookieUrl)

    fun isLoggedIn(cookie: String?): Boolean = cookie != null && cookie.contains("$marker=")

    fun wipeWebViewCookies() {
        val cm = CookieManager.getInstance()
        val keep = if (provider == SyncProvider.Spotify) emptyList() else spotifySessionCookies(cm)
        if (keep.isEmpty()) {
            cm.removeAllCookies(null)
            cm.flush()
            return
        }
        cm.removeAllCookies {
            for (c in keep) cm.setCookie(SPOTIFY_URL, "$c; Max-Age=$SESSION_MAX_AGE_S; Domain=.spotify.com; Path=/; Secure; HttpOnly")
            cm.flush()
        }
    }

    private fun spotifySessionCookies(cm: CookieManager): List<String> =
        cm
            .getCookie(SPOTIFY_URL)
            .orEmpty()
            .split(';')
            .map { it.trim() }
            .filter { c -> SPOTIFY_KEEP.any { c.startsWith("$it=") && c.length > it.length + 1 } }

    companion object {
        private const val SPOTIFY_URL = "https://open.spotify.com"
        private const val SESSION_MAX_AGE_S = 365L * 24 * 3600
        private val SPOTIFY_KEEP = listOf("sp_dc", "sp_key")

        val YoutubeMusic =
            WebLogin(
                SyncProvider.YoutubeMusic,
                "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com",
                "https://music.youtube.com",
                "SAPISID",
            )
        val AppleMusic =
            WebLogin(
                SyncProvider.AppleMusic,
                "https://music.apple.com",
                "https://music.apple.com",
                "media-user-token",
            )
        val Spotify =
            WebLogin(
                SyncProvider.Spotify,
                "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
                "https://open.spotify.com",
                "sp_dc",
            )
    }
}

class AndroidPkceCrypto : id.my.aurely.shared.sync.remote.PkceCrypto {
    private val random = java.security.SecureRandom()
    private val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    override fun newVerifier(): String = buildString { repeat(VERIFIER_LEN) { append(alphabet[random.nextInt(alphabet.length)]) } }

    override fun challengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return android.util.Base64.encodeToString(
            digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP,
        )
    }

    override fun newState(): String {
        val bytes = ByteArray(STATE_BYTES).also { random.nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val VERIFIER_LEN = 64
        const val STATE_BYTES = 16
    }
}
