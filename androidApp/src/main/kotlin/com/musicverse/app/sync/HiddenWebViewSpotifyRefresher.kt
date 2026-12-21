package com.musicverse.app.sync

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.musicverse.app.ui.settings.MOBILE_CHROME_UA
import com.musicverse.app.ui.settings.PLAYER_ORIGIN
import com.musicverse.app.ui.settings.SPOTIFY_BRIDGE
import com.musicverse.app.ui.settings.SpotifyTokenBridge
import com.musicverse.app.ui.settings.TOKEN_HOOK_JS
import com.musicverse.app.ui.settings.grantSpotifyProtectedMedia
import com.musicverse.app.ui.settings.interceptSpotifyToken
import com.musicverse.shared.sync.remote.SpotifyWebRefresher
import com.musicverse.shared.sync.remote.SpotifyWebSession
import com.musicverse.shared.sync.remote.WebRefreshOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Penyegar token Spotify jalur web (TIDAK RESMI): memuat `open.spotify.com` di [WebView] yang tidak pernah
 * ditampilkan. Cookie sesi masih ada di WebView (sengaja tidak dihapus setelah login jalur web), jadi web player
 * meminta token baru ke `/api/token` dan kait JS yang sama dengan layar login ([TOKEN_HOOK_JS]) menangkapnya.
 *
 * - Cookie `sp_dc` dicek dulu: tanpa itu tidak ada yang dimuat dan hasilnya langsung [WebRefreshOutcome.SessionGone].
 * - Dialihkan ke `accounts.spotify.com` (halaman login) = cookie tidak berlaku = [WebRefreshOutcome.SessionGone].
 * - Hanya sesi anonim yang terlihat sampai [timeoutMs] = [WebRefreshOutcome.SessionGone]; tidak ada token sama sekali
 *   = [WebRefreshOutcome.Unavailable] (bukan tanda sesi mati).
 * - WebView selalu dibongkar di `finally` (juga saat dibatalkan). Hanya `https` yang dimuat. Token tidak dicatat.
 *
 * Berjalan di utas utama dan butuh beberapa detik. Paling mulus saat aplikasi terbuka; dari Worker latar belakang
 * Android boleh membekukan proses atau menunda JavaScript, jadi di sana kegagalan = [WebRefreshOutcome.Unavailable]
 * (Worker mengulang paling banyak sesuai aturannya, tidak menandai "Masuk lagi").
 */
class HiddenWebViewSpotifyRefresher(
    context: Context,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : SpotifyWebRefresher {
    private val appContext = context.applicationContext

    override suspend fun refresh(): WebRefreshOutcome =
        withContext(Dispatchers.Main) {
            val cookies = CookieManager.getInstance().getCookie(PLAYER_ORIGIN)
            if (cookies == null || !cookies.contains("$SESSION_COOKIE=")) {
                WebRefreshOutcome.SessionGone
            } else {
                loadHidden()
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadHidden(): WebRefreshOutcome {
        val result = CompletableDeferred<WebRefreshOutcome>()
        var sawAnonymous = false
        val webView = WebView(appContext)
        try {
            webView.settings.javaScriptEnabled = true // web player tidak jalan tanpa JS
            webView.settings.domStorageEnabled = true
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            webView.settings.setSupportMultipleWindows(false)
            webView.settings.saveFormData = false
            webView.settings.userAgentString = MOBILE_CHROME_UA // sama dengan layar login (tanpa penanda "; wv")
            webView.webChromeClient =
                object : android.webkit.WebChromeClient() {
                    override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                        grantSpotifyProtectedMedia(request)
                    }
                }
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            val onBody: (String) -> Unit = { body ->
                if (SpotifyWebSession.parseTokenPayload(body, System.currentTimeMillis()) != null) {
                    result.complete(WebRefreshOutcome.Token(body))
                } else if (SpotifyWebSession.isAnonymousPayload(body)) {
                    sawAnonymous = true
                }
            }
            webView.addJavascriptInterface(SpotifyTokenBridge(onBody), SPOTIFY_BRIDGE)
            webView.webViewClient =
                object : WebViewClient() {
                    private var reloaded = false

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val url = request.url.toString()
                        if (url.startsWith(LOGIN_ORIGIN)) {
                            result.complete(WebRefreshOutcome.SessionGone) // diminta login ulang: cookie tidak berlaku
                            return true
                        }
                        return request.url.scheme != "https" // skema lain diblokir, tidak diteruskan ke sistem
                    }

                    // Utas latar: tangkap /api/token langsung, tanpa bergantung waktu suntikan JS. CompletableDeferred aman lintas utas.
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): android.webkit.WebResourceResponse? = if (result.isCompleted) null else interceptSpotifyToken(request, onBody)

                    override fun onPageStarted(
                        view: WebView,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        if (url != null && url.startsWith(LOGIN_ORIGIN)) result.complete(WebRefreshOutcome.SessionGone)
                        if (url != null && url.startsWith(PLAYER_ORIGIN)) view.evaluateJavascript(TOKEN_HOOK_JS, null)
                    }

                    override fun onPageFinished(
                        view: WebView,
                        url: String?,
                    ) {
                        if (url == null || !url.startsWith(PLAYER_ORIGIN) || result.isCompleted) return
                        view.evaluateJavascript(TOKEN_HOOK_JS, null)
                        // Seperti layar login: bila token belum tertangkap, muat ulang SEKALI (suntikan pasti mendahului skrip halaman).
                        if (!reloaded) {
                            reloaded = true
                            view.postDelayed({ if (!result.isCompleted) view.reload() }, RELOAD_AFTER_MS)
                        }
                    }
                }
            webView.loadUrl("$PLAYER_ORIGIN/")
            return withTimeoutOrNull(timeoutMs) { result.await() }
                ?: if (sawAnonymous) WebRefreshOutcome.SessionGone else WebRefreshOutcome.Unavailable
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 25_000L
        const val RELOAD_AFTER_MS = 8_000L
        const val SESSION_COOKIE = "sp_dc"
        const val LOGIN_ORIGIN = "https://accounts.spotify.com"
    }
}
