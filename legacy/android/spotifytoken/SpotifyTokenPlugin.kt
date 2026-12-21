package com.musicverse.app.spotifytoken

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import org.json.JSONObject

/**
 * Token anonim pemutar web Spotify TANPA akun dan TANPA token developer: WebView tersembunyi memuat open.spotify.com,
 * lalu skrip yang disuntik membaca balasan `/api/token` yang diminta halaman itu sendiri. Tidak ada rahasia yang
 * diekstrak dari kode Spotify. Jalur tidak resmi: bisa mati kapan saja bila Spotify mengubah pemutar webnya.
 * Daftarkan di MainActivity: registerPlugin(SpotifyTokenPlugin::class.java). Butuh dependensi androidx.webkit:webkit.
 */
@CapacitorPlugin(name = "SpotifyToken")
class SpotifyTokenPlugin : Plugin() {
    private val main = Handler(Looper.getMainLooper())

    private val hook =
        """
        (function () {
          if (window.__mvHooked) return; window.__mvHooked = true;
          var isTok = function (u) { try { var a = new URL(u, location.href);
            return a.protocol === 'https:' && a.hostname === 'open.spotify.com' && a.pathname === '/api/token'; } catch (e) { return false; } };
          var report = function (b) { try { MvSpotify.onTokenPayload(b); } catch (e) {} };
          var f = window.fetch;
          window.fetch = function (i, o) {
            var u = typeof i === 'string' ? i : (i && i.url);
            var p = f.apply(this, arguments);
            if (isTok(u)) p.then(function (r) { r.clone().text().then(report); }).catch(function () {});
            return p;
          };
        })();
        """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    @PluginMethod
    fun mint(call: PluginCall) {
        main.post {
            val web = WebView(context)
            var done = false
            fun finish(result: JSObject?, error: String?) {
                if (done) return
                done = true
                main.removeCallbacksAndMessages(null)
                web.stopLoading()
                web.destroy()
                if (result != null) call.resolve(result) else call.reject(error ?: "gagal")
            }
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onTokenPayload(body: String) {
                        val json = runCatching { JSONObject(body) }.getOrNull() ?: return
                        val token = json.optString("accessToken")
                        if (token.isEmpty()) return
                        val out =
                            JSObject().put("accessToken", token)
                                .put("expiresAtMs", json.optLong("accessTokenExpirationTimestampMs", 0L))
                        main.post { finish(out, null) }
                    }
                },
                "MvSpotify",
            )
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, hook, setOf("https://open.spotify.com"))
            }
            web.webViewClient =
                object : WebViewClient() {
                    override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) {
                        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) v.evaluateJavascript(hook, null)
                    }
                }
            main.postDelayed({ finish(null, "waktu habis") }, 20_000)
            web.loadUrl("https://open.spotify.com/")
        }
    }
}
