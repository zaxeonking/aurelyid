package id.my.aurely.app.sync

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import id.my.aurely.app.ui.settings.MOBILE_CHROME_UA
import id.my.aurely.app.ui.settings.PLAYER_ORIGIN
import id.my.aurely.app.ui.settings.SPOTIFY_BRIDGE
import id.my.aurely.app.ui.settings.SpotifyTokenBridge
import id.my.aurely.app.ui.settings.TOKEN_HOOK_JS
import id.my.aurely.app.ui.settings.grantSpotifyProtectedMedia
import id.my.aurely.app.ui.settings.interceptSpotifyToken
import id.my.aurely.shared.sync.remote.SpotifyWebRefresher
import id.my.aurely.shared.sync.remote.SpotifyWebSession
import id.my.aurely.shared.sync.remote.WebRefreshOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            webView.settings.setSupportMultipleWindows(false)
            webView.settings.saveFormData = false
            webView.settings.userAgentString = MOBILE_CHROME_UA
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
                            result.complete(WebRefreshOutcome.SessionGone)
                            return true
                        }
                        return request.url.scheme != "https"
                    }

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
