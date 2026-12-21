package com.musicverse.app.ui.settings

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvIcon
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvWebHostEffect
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.WebLogin
import com.musicverse.shared.sync.remote.AppleMusicAuth
import com.musicverse.shared.sync.remote.SpotifyAuthRequest
import com.musicverse.shared.sync.remote.SpotifyCallback
import com.musicverse.shared.sync.remote.SpotifyPkce
import com.musicverse.shared.sync.remote.SpotifyWebSession

/**
 * Layar login di dalam aplikasi (WebView). Dua jalur, sengaja berbeda:
 *
 * - **Spotify** (resmi): memuat alamat otorisasi PKCE [spotify]. Pengalihan ke `musicverse://spotify-callback` DICEGAT
 *   di [WebViewClient.shouldOverrideUrlLoading] (tidak pernah keluar ke sistem), kodenya dikirim ke [onSpotifyCode].
 *   `state` dicek; callback dengan `state` lain diabaikan.
 * - **YouTube Music** (tidak resmi): memuat login Google lalu, setelah halaman `music.youtube.com` selesai dan cookie
 *   memuat `SAPISID`, mengirim cookie ke [onYoutubeCookie]. Cookie WebView langsung dihapus sesudahnya (satu salinan
 *   saja, yang terenkripsi). Google sering menolak login lewat WebView; itu tidak diakali di sini (lihat catatan).
 *
 * - **Spotify tanpa Client ID** (tidak resmi, [spotifyWeb] = true): memuat login web Spotify; di halaman `open.spotify.com`
 *   menyuntik JavaScript yang membaca respons `open.spotify.com/api/token` milik web player sendiri, lalu
 *   mengirimnya ke [onSpotifyWebToken]. Respons yang bukan token sah (mis. sesi anonim) diabaikan sampai login
 *   benar-benar selesai. Cookie WebView SENGAJA dibiarkan (dan dihapus saat keluar) supaya "Masuk lagi" setelah
 *   token habis (~1 jam) tidak perlu mengetik ulang.
 *
 * Cookie/token/URL TIDAK pernah dicatat ke log. Hanya `https` yang dimuat di WebView; skema lain diblokir.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(
    provider: SyncProvider,
    spotify: SpotifyAuthRequest?,
    contentPadding: PaddingValues,
    onSpotifyCode: (code: String, verifier: String) -> Unit,
    onYoutubeCookie: (String) -> Unit,
    onFailed: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    spotifyWeb: Boolean = false,
    onSpotifyWebToken: (String) -> Unit = {},
    /** Apple Music: header `Cookie` music.apple.com yang memuat `media-user-token` (disaring model sebelum disimpan). */
    onAppleCookie: (String) -> Unit = {},
) {
    BackHandler(onBack = onCancel)
    MvWebHostEffect() // shell berhenti merekam/menyamarkan halaman selama WebView ada (kalau tidak, WebView kosong)
    val c = MvTheme.colors
    val login =
        when (provider) {
            SyncProvider.YoutubeMusic -> WebLogin.YoutubeMusic
            SyncProvider.AppleMusic -> WebLogin.AppleMusic
            SyncProvider.Spotify -> WebLogin.Spotify
        }
    val web = provider == SyncProvider.Spotify && spotifyWeb
    val startUrl = if (web) login.loginUrl else if (provider == SyncProvider.Spotify) spotify?.url else login.loginUrl
    val start = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val end = contentPadding.calculateEndPadding(LayoutDirection.Ltr)
    // LAYAR PENUH: dialog tanpa batas lebar menutupi seluruh layar (termasuk kepala MusicVerse dan bilah navigasi
    // mengambang milik shell), jadi halaman login tidak lagi terjepit di kotak kecil. Tombol kembali = batal.
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
    Column(
        modifier = Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LoginHeader(provider, onCancel)
        if (startUrl == null) {
            // Spotify tanpa percobaan login (Client ID belum valid): jangan tampilkan WebView kosong.
            BasicText(stringResource(R.string.account_sync_msg_bad_client_id), style = MvTheme.type.body.copy(color = c.ink))
            return@Column
        }
        // Halaman login gagal dimuat (jaringan, atau Spotify/Google menolak): tampilkan kodenya, bukan layar kosong.
        var loadError by remember(provider, web) { mutableStateOf<String?>(null) }
        var progress by remember(provider, web) { mutableStateOf(0) }
        // Jalur web Spotify: begitu halaman web player (open.spotify.com) mulai dimuat, WebView DISEMBUNYIKAN dan diganti
        // layar "Menghubungkan"; layar menutup sendiri begitu token tertangkap, jadi beranda Spotify tidak pernah terlihat.
        // Kalau token tak kunjung datang (mis. sesi anonim), WebView ditampilkan lagi setelah [PLAYER_HIDE_MAX_MS].
        var playerPhase by remember(provider, web) { mutableStateOf(false) }
        var revealAnyway by remember(provider, web) { mutableStateOf(false) }
        LaunchedEffect(playerPhase) {
            if (playerPhase) {
                delay(PLAYER_HIDE_MAX_MS)
                revealAnyway = true
            }
        }
        val hideWeb = web && playerPhase && !revealAnyway
        // DIAGNOSTIK sementara (hanya di layar, tidak dicatat): host+path halaman, judul, jumlah teks/elemen body, galat konsol.
        var debug by remember(provider, web) { mutableStateOf("") }
        val client =
            remember(provider, spotify, web) {
                val onCookie = if (provider == SyncProvider.AppleMusic) onAppleCookie else onYoutubeCookie
                LoginClient(login, spotify, onSpotifyCode, onCookie, onFailed, web, onSpotifyWebToken, onDebug = { debug = it }, onPlayerPhase = { playerPhase = it }) { loadError = it }
            }
        // Apple Music: masuk terjadi di dalam iframe Apple (tanpa navigasi halaman utama), jadi cookie `media-user-token`
        // diperiksa juga tiap detik selama layar terbuka (selain di onPageFinished/onLoadResource).
        if (provider == SyncProvider.AppleMusic) {
            LaunchedEffect(client) {
                while (true) {
                    delay(APPLE_POLL_MS)
                    client.pollAppleCookie()
                }
            }
        }
        loadError?.let { code ->
            BasicText(
                stringResource(R.string.account_sync_login_load_error, code),
                style = MvTheme.type.caption.copy(color = c.danger),
                modifier = Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(12.dp),
            )
        }
        if (loadError == null && progress < 100) {
            BasicText(
                stringResource(R.string.remote_loading),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (SHOW_DEBUG && debug.isNotEmpty()) {
            BasicText(debug, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(horizontal = 4.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                // Mulai dari sesi bersih: cookie sisa tidak boleh membuat login tampak berhasil tanpa pengguna masuk.
                // Kecuali jalur web Spotify: di sana cookie sisa = sesi yang sah, dan tokennya dibuktikan oleh web player.
                if (!web) login.wipeWebViewCookies()
                WebView(ctx).apply {
                    // Sudut membulat di tingkat View (outline), bukan clip Compose: clip Compose pada WebView memicu layar kosong.
                    val radiusPx = 0f // layar penuh: tanpa sudut membulat
                    outlineProvider =
                        object : android.view.ViewOutlineProvider() {
                            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                            }
                        }
                    clipToOutline = true
                    settings.javaScriptEnabled = true // halaman login Google/Spotify tidak jalan tanpa JS
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportMultipleWindows(false)
                    settings.saveFormData = false
                    // Spotify/Google sering menolak atau mengosongkan halaman login bila UA mengaku WebView ("; wv").
                    // Pakai UA Chrome biasa (UA bawaan tanpa penanda WebView).
                    // Hanya Spotify: login YouTube Music/Google sudah jalan, jangan diubah.
                    client.defaultUa = settings.userAgentString
                    if (provider == SyncProvider.Spotify) {
                        // UA Chrome Android lengkap & tetap (bukan UA HP yang diedit): model/versi asli HP bisa membuat halaman
                        // Spotify tampil kosong; aplikasi lain yang login Spotify di WebView memakai UA generik seperti ini.
                        settings.userAgentString = MOBILE_CHROME_UA
                    }
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    setBackgroundColor(android.graphics.Color.WHITE) // halaman kosong tampak putih, bukan hitam
                    settings.databaseEnabled = true
                    // Beberapa ROM (MIUI/HyperOS) memaksa mode gelap pada WebView: halaman kosong/putih jadi gelap dan tampak "hilang".
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        @Suppress("DEPRECATION")
                        settings.forceDark = android.webkit.WebSettings.FORCE_DARK_OFF
                    }
                    setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                    // Mode gelap paksa tingkat sistem/ROM (MIUI/HyperOS) menggelapkan warna teks halaman bertema gelap seperti Spotify:
                    // teks jadi gelap di atas latar gelap = tampak kosong (len>0 tapi tak terlihat). Tolak untuk View ini.
                    if (android.os.Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
                    if (android.os.Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = false
                    webChromeClient =
                        object : WebChromeClient() {
                            // Web player Spotify memeriksa EME/Widevine; tanpa izin ini muncul "Spotify won't work if you block
                            // protected content" dan /api/token tidak pernah diminta (token tak tertangkap).
                            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                                grantSpotifyProtectedMedia(request)
                            }

                            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                                if (SHOW_DEBUG && m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                                    debug = (debug.lineSequence().firstOrNull().orEmpty() + "\nJS: " + m.message().take(90))
                                }
                                return true
                            }

                            override fun onProgressChanged(
                                view: WebView,
                                newProgress: Int,
                            ) {
                                progress = newProgress
                            }
                        }
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true) // alur masuk Google memakainya
                    webViewClient = client
                    if (web) addJavascriptInterface(SpotifyTokenBridge(client::onWebTokenPayload), SPOTIFY_BRIDGE)
                    loadUrl(startUrl)
                }
            },
            update = { it.visibility = if (hideWeb) View.INVISIBLE else View.VISIBLE }, // tetap berjalan, hanya tak terlihat
            onRelease = {
                it.stopLoading()
                it.destroy()
            },
        )
        if (hideWeb) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                com.musicverse.app.designsystem.MvLoadingDots()
                BasicText(
                    stringResource(R.string.account_login_connecting, stringResource(R.string.account_sync_spotify)),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                )
            }
        }
        }
        LoginFooter(provider)
    }
    }
}

/** Kepala halaman login: tombol tutup (X), tanda penyedia, dan "Sign in to {penyedia}". */
@Composable
private fun LoginHeader(
    provider: SyncProvider,
    onCancel: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val name = stringResource(providerNameRes(provider))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(MvTheme.dims.touch)
                    .mvPressScale(source)
                    .clip(CircleShape)
                    .mvFocusRing(source, CircleShape)
                    .mvClickable(source, true, onCancel),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { MvIcon(MvIcons.Close, stringResource(R.string.account_sync_login_cancel), tint = c.ink) }
        ProviderMark(provider, 28.dp)
        BasicText(
            stringResource(R.string.account_login_title, name),
            style = MvTheme.type.bodyLarge.copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** Catatan di bawah halaman login: halaman ini milik penyedia, MusicVerse tidak melihat kata sandi. */
@Composable
private fun LoginFooter(provider: SyncProvider) {
    val c = MvTheme.colors
    val name = stringResource(providerNameRes(provider))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        MvIcon(SettingsIcons.Lock, contentDescription = null, tint = c.inkMuted, size = 16.dp)
        BasicText(
            stringResource(R.string.account_login_footer, name),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.weight(1f),
        )
    }
}

private class LoginClient(
    private val login: WebLogin,
    private val spotify: SpotifyAuthRequest?,
    private val onSpotifyCode: (String, String) -> Unit,
    private val onCookie: (String) -> Unit,
    private val onFailed: () -> Unit,
    private val web: Boolean,
    private val onSpotifyWebToken: (String) -> Unit,
    private val onDebug: (String) -> Unit = {},
    private val onPlayerPhase: (Boolean) -> Unit = {},
    private val onLoadError: (String) -> Unit = {},
) : WebViewClient() {
    private var finished = false

    /** UA bawaan WebView (sebelum diubah); dipakai sebagai percobaan ulang kalau halaman Spotify tampil kosong. */
    var defaultUa: String = ""
    private var uaAttempt = 0
    private var reloadScheduled = false
    private var reloaded = false

    /** Dipanggil di utas utama oleh [SpotifyTokenBridge]. Hanya isi yang lolos validasi yang menyelesaikan login. */
    fun onWebTokenPayload(body: String) {
        if (finished) return
        if (SpotifyWebSession.parseTokenPayload(body, System.currentTimeMillis()) == null) return // anonim/rusak: tunggu
        // Token anonim (web player memintanya sebelum pengguna masuk) bisa lolos parse bila Spotify tidak mengirim
        // `isAnonymous`; layar lalu menutup sendiri sebelum login. Syarat tambahan: cookie sesi `sp_dc` harus sudah ada
        // (hanya ada setelah benar-benar masuk). Belum ada = tunggu; pemuatan berikutnya (setelah login) menangkap lagi.
        if (!login.isLoggedIn(login.readCookie())) return
        done(wipeCookies = false) { onSpotifyWebToken(body) }
    }

    /** Sertifikat bermasalah: tetap ditolak (bawaan), tapi tampilkan kodenya supaya tidak tampak kosong. */
    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
        if (!finished) onLoadError("ssl")
    }

    /** Hanya halaman utama (bukan gambar/iklan yang gagal). Yang dilaporkan hanya KODE, tanpa URL. */
    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame && !finished) onLoadError(error.errorCode.toString())
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        if (request.isForMainFrame && !finished && errorResponse.statusCode >= 400) onLoadError("HTTP ${errorResponse.statusCode}")
    }

    /**
     * Halaman Spotify kadang selesai dimuat tapi kosong (JS-nya tidak merender di UA tertentu). Cek isi body ~3,5 dtk
     * setelah selesai; kosong -> ganti UA dan muat ulang halaman login: (1) UA bawaan WebView, (2) UA Chrome desktop.
     */
    private fun scheduleBlankCheck(view: WebView) {
        val attemptAtSchedule = uaAttempt
        view.postDelayed({
            if (finished || uaAttempt != attemptAtSchedule || uaAttempt >= 2) return@postDelayed
            view.evaluateJavascript("(function(){var b=document.body;return b?b.innerText.length:-1})()") { r ->
                val len = r?.trim('"')?.toIntOrNull() ?: -1
                if (len > 0 || finished || uaAttempt != attemptAtSchedule) return@evaluateJavascript
                uaAttempt++
                view.settings.userAgentString = if (uaAttempt == 1 && defaultUa.isNotEmpty()) defaultUa else DESKTOP_UA
                onDebug("Login page blank; retrying")
                view.loadUrl(login.loginUrl)
            }
        }, BLANK_CHECK_MS)
    }

    /** Pulihkan tata letak halaman login Spotify yang runtuh: segera, lalu ulangi (halaman dirender ulang oleh JS-nya). */
    private fun fixLayout(view: WebView) {
        view.evaluateJavascript(NO_ANIM_JS, null)
        view.postDelayed({ view.evaluateJavascript(NO_ANIM_JS, null) }, 300)
        view.postDelayed({ view.evaluateJavascript(NO_ANIM_JS, null) }, 1200)
    }

    override fun onPageCommitVisible(view: WebView, url: String?) {
        if (web && !finished) fixLayout(view)
    }

    private fun webViewVersion(): String =
        if (android.os.Build.VERSION.SDK_INT >= 26) WebView.getCurrentWebViewPackage()?.versionName ?: "?" else "?"

    private fun isPlayer(url: String?): Boolean = web && url != null && url.startsWith(PLAYER_ORIGIN)

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val url = request.url.toString()
        if (login.provider == SyncProvider.Spotify && spotify != null && url.startsWith(SpotifyPkce.REDIRECT_URI)) {
            if (finished) return true
            when (val cb = SpotifyPkce.parseCallback(url, spotify.state)) {
                is SpotifyCallback.Code -> done { onSpotifyCode(cb.code, spotify.verifier) }
                is SpotifyCallback.Denied -> done(action = onFailed)
                SpotifyCallback.StateMismatch, SpotifyCallback.NotACallback -> Unit // bukan jawaban percobaan ini: abaikan
            }
            return true
        }
        // Hanya https di dalam WebView. Skema lain (intent://, musicverse://, market://...) diblokir, tidak diteruskan ke sistem.
        return request.url.scheme != "https"
    }

    override fun onPageFinished(
        view: WebView,
        url: String?,
    ) {
        if (web && !finished) scheduleBlankCheck(view)
        // Diagnostik: apakah halaman benar-benar punya isi dan di mana elemen-elemennya (hanya di layar, tidak dicatat).
        if (web) fixLayout(view)
        if (SHOW_DEBUG) view.postDelayed({
            view.evaluateJavascript(DIAG_JS) { r ->
                onDebug((r ?: "").trim('"').replace("\\n", "\n").replace("\\\"", "'").take(1200) + "\nview=" + view.width + "x" + view.height + " wv=" + webViewVersion())
            }
        }, 1500)
        if (isPlayer(url) && !finished) {
            // Suntikan kedua untuk jaga-jaga; bila token belum tertangkap setelah beberapa detik, muat ulang SEKALI
            // (suntikan di onPageStarted lalu pasti mendahului skrip halaman).
            view.evaluateJavascript(TOKEN_HOOK_JS, null)
            if (!reloadScheduled) {
                reloadScheduled = true
                view.postDelayed({ if (!finished && !reloaded) { reloaded = true; view.reload() } }, RELOAD_AFTER_MS)
            }
        }
        if (finished) return
        if (login.provider == SyncProvider.AppleMusic) {
            // Halaman masuk Apple hanya terbuka lewat tombol "Sign In" di beranda (tidak ada URL langsung), jadi ketuk otomatis
            // supaya pengguna langsung melihat layar "Continue with Email" tanpa mengetuknya sendiri (lihat APPLE_SIGNIN_JS).
            view.evaluateJavascript(APPLE_SIGNIN_JS, null)
            pollAppleCookie()
            return
        }
        if (login.provider != SyncProvider.YoutubeMusic) return
        if (url == null || !url.startsWith(login.cookieUrl)) return
        val cookie = login.readCookie()
        if (login.isLoggedIn(cookie) && cookie != null) {
            done {
                onCookie(cookie)
            }
        }
    }

    /** Apple Music: selesai begitu cookie `media-user-token` ada (sekali; [done] menjaga). Dipanggil juga oleh polling layar. */
    fun pollAppleCookie() {
        if (finished || login.provider != SyncProvider.AppleMusic) return
        val cookie = login.readCookie()
        if (cookie != null && AppleMusicAuth.isLoggedIn(cookie)) done { onCookie(cookie) }
    }

    override fun onLoadResource(
        view: WebView?,
        url: String?,
    ) {
        pollAppleCookie()
    }

    override fun onPageStarted(
        view: WebView,
        url: String?,
        favicon: Bitmap?,
    ) {
        if (isPlayer(url) && !finished) {
            onPlayerPhase(true)
            view.evaluateJavascript(TOKEN_HOOK_JS, null)
        }
        // Apple: pasang selubung + ketuk otomatis sedini mungkin supaya beranda tidak sempat tampil.
        if (login.provider == SyncProvider.AppleMusic && !finished) view.evaluateJavascript(APPLE_SIGNIN_JS, null)
    }

    /** Utas latar. Menangkap `/api/token` langsung (lihat [interceptSpotifyToken]); hanya jalur web Spotify. */
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        if (!web || finished) return null
        return interceptSpotifyToken(request) { body -> Handler(Looper.getMainLooper()).post { onWebTokenPayload(body) } }
    }

    /** Sekali saja, lalu (kecuali jalur web) hapus cookie WebView supaya tidak ada dua salinan sesi. */
    private fun done(
        wipeCookies: Boolean = true,
        action: () -> Unit,
    ) {
        finished = true
        action()
        if (wipeCookies) login.wipeWebViewCookies()
    }
}

/**
 * Beri izin media terlindung (Widevine/EME) HANYA untuk `open.spotify.com`; izin lain (kamera, mikrofon, dll.) ditolak.
 * Dipanggil dari WebChromeClient layar login dan penyegar tersembunyi.
 */
internal fun grantSpotifyProtectedMedia(request: android.webkit.PermissionRequest) {
    val fromPlayer = request.origin.scheme == "https" && request.origin.host == "open.spotify.com"
    val wanted = request.resources.filter { it == android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
    if (fromPlayer && wanted.isNotEmpty()) request.grant(wanted.toTypedArray()) else request.deny()
}


/**
 * Jalur penangkap token yang TIDAK bergantung waktu suntikan JS: permintaan GET `open.spotify.com/api/token` dari web
 * player dijalankan di sini (dengan header dan cookie WebView yang sama), isinya diteruskan ke [onBody], lalu jawabannya
 * dikembalikan ke halaman apa adanya. Hanya jawaban 2xx yang dipakai; selain itu (atau galat apa pun) mengembalikan
 * null = WebView memuat permintaan aslinya sendiri dan kait JS ([TOKEN_HOOK_JS]) tetap berjalan sebagai cadangan.
 * Dipanggil di utas latar oleh WebView; [onBody] harus memindahkan kerjanya ke utas utama sendiri.
 */
internal fun interceptSpotifyToken(
    request: WebResourceRequest,
    onBody: (String) -> Unit,
): WebResourceResponse? {
    val u = request.url
    if (request.method != "GET" || u.scheme != "https" || u.host != "open.spotify.com" || u.path != "/api/token") return null
    return try {
        val cookies = CookieManager.getInstance()
        val conn = java.net.URL(u.toString()).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.requestMethod = "GET"
        request.requestHeaders.forEach { (k, v) ->
            if (!k.equals("Accept-Encoding", true) && !k.equals("Cookie", true) && !k.equals("Host", true)) conn.setRequestProperty(k, v)
        }
        cookies.getCookie(u.toString())?.let { conn.setRequestProperty("Cookie", it) }
        val code = conn.responseCode
        if (code !in 200..299) return null
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.headerFields["Set-Cookie"]?.forEach { cookies.setCookie(u.toString(), it) }
        val body = String(bytes, Charsets.UTF_8)
        if (body.length <= MAX_PAYLOAD_CHARS) onBody(body)
        val skip = setOf("content-encoding", "content-length", "transfer-encoding", "set-cookie")
        val headers = HashMap<String, String>()
        conn.headerFields.forEach { (k, v) -> if (k != null && k.lowercase() !in skip) headers[k] = v.joinToString(", ") }
        val mime = conn.contentType?.substringBefore(';')?.trim()?.ifEmpty { null } ?: "application/json"
        WebResourceResponse(mime, "utf-8", code, conn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK", headers, java.io.ByteArrayInputStream(bytes))
    } catch (e: Exception) {
        null
    }
}

internal const val SPOTIFY_BRIDGE = "MvSpotify"
internal const val PLAYER_ORIGIN = "https://open.spotify.com"
private const val RELOAD_AFTER_MS = 8_000L

/** Batas waktu menyembunyikan web player menunggu token; lewat ini WebView ditampilkan lagi supaya pengguna tidak terjebak. */
private const val PLAYER_HIDE_MAX_MS = 15_000L
private const val BLANK_CHECK_MS = 3_500L

/** Selang periksa cookie `media-user-token` Apple Music selama layar login terbuka. */
private const val APPLE_POLL_MS = 1_000L

/** Baris diagnostik di layar login. Mati: teks panjangnya memakan tinggi layar sampai WebView menyusut jadi ~67px. */
private const val SHOW_DEBUG = false

/** Matikan animasi/transisi CSS dan pulihkan tata letak yang runtuh (html/body tinggi 0, <main> absolute setinggi 48px). */
/**
 * Membuka layar masuk Apple (dialog "Continue with Email") otomatis, tanpa pengguna melihat/mengetuk beranda dulu.
 * Apple tidak punya URL langsung ke dialog itu (hanya terbuka lewat tombol "Sign In" beranda), jadi:
 * 1) Selubung gelap + spinner menutup beranda sejak halaman mulai dimuat (maks. 8 dtk; hilang begitu dialog muncul).
 * 2) Tiap 250 ms cari tombol "Sign In"/"Masuk" yang TERLIHAT (menelusuri shadow root; tombol tersembunyi di menu samping diabaikan)
 *    lalu kirim urutan pointer/mouse/click penuh (bukan hanya `click()`, karena sebagian pendengar memakai pointer event).
 * 3) Dialog dianggap terbuka bila ada iframe besar (lebih dari 200 px) yang terlihat. Belum terbuka 1,8 dtk setelah ketukan = ketuk lagi
 *    (maks. 4 kali, dalam 20 dtk). Setelah dialog terlihat sekali, skrip berhenti total, jadi bila pengguna menutup dialog
 *    tidak ada ketukan ulang. Gagal menemukan tombol = selubung hilang dan pengguna mengetuk "Sign In" sendiri seperti biasa.
 * Dipasang di onPageStarted DAN onPageFinished; penjaga `__mvAppleRun` membuatnya hanya berjalan sekali per dokumen.
 */
private const val APPLE_SIGNIN_JS =
    """
(function () {
  if (location.hostname !== 'music.apple.com' || window.__mvAppleRun) return;
  window.__mvAppleRun = true;
  var COVER_MS = 8000, TOTAL_MS = 20000, RETRY_MS = 1800, MAX_CLICKS = 4;
  var started = Date.now(), clicks = 0, lastClick = 0, coverGone = false;

  function showCover() {
    var host = document.documentElement;
    if (!host || document.getElementById('mv-apple-cover')) return;
    var st = document.createElement('style');
    st.id = 'mv-apple-cover-st';
    st.textContent = '@keyframes mvspin{to{transform:rotate(360deg)}}' +
      '#mv-apple-cover{position:fixed;top:0;left:0;right:0;bottom:0;z-index:2147483647;background:#1c1c1e;display:flex;align-items:center;justify-content:center}' +
      '#mv-apple-cover i{width:32px;height:32px;border:3px solid #48484a;border-top-color:#fff;border-radius:50%;animation:mvspin .8s linear infinite}';
    var d = document.createElement('div');
    d.id = 'mv-apple-cover';
    d.appendChild(document.createElement('i'));
    host.appendChild(st);
    host.appendChild(d);
  }
  function hideCover() {
    coverGone = true;
    var ids = ['mv-apple-cover', 'mv-apple-cover-st'];
    for (var i = 0; i < ids.length; i++) { var e = document.getElementById(ids[i]); if (e && e.parentNode) e.parentNode.removeChild(e); }
  }
  function all(root, out) {
    var els = root.querySelectorAll('*');
    for (var i = 0; i < els.length; i++) {
      out.push(els[i]);
      if (els[i].shadowRoot) all(els[i].shadowRoot, out);
    }
    return out;
  }
  function visible(el) {
    var r = el.getBoundingClientRect();
    if (r.width < 8 || r.height < 8) return false;
    var cs = getComputedStyle(el);
    return cs.visibility !== 'hidden' && cs.display !== 'none' && cs.opacity !== '0';
  }
  function label(el) {
    return (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
  }
  function isSignIn(el) {
    var t = label(el);
    if (t.length < 20 && (t === 'sign in' || t === 'masuk' || t === 'log in' || t === 'login' || t === 'sign-in')) return true;
    var a = ((el.className && el.className.baseVal === undefined ? el.className : '') + ' ' + (el.getAttribute('data-testid') || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
    return /sign-?in/.test(a) && (el.tagName === 'BUTTON' || el.tagName === 'A' || el.getAttribute('role') === 'button');
  }
  function findButton(els) {
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (el.tagName === 'SCRIPT' || el.tagName === 'STYLE' || !isSignIn(el)) continue;
      var target = (el.closest && el.closest('button,a,[role=button]')) || el;
      if (visible(target)) return target;
    }
    return null;
  }
  function press(el) {
    var names = ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'];
    for (var i = 0; i < names.length; i++) {
      var C = (names[i].indexOf('pointer') === 0 && window.PointerEvent) ? PointerEvent : MouseEvent;
      el.dispatchEvent(new C(names[i], { bubbles: true, cancelable: true, composed: true, view: window }));
    }
  }
  function dialogOpen(els) {
    for (var i = 0; i < els.length; i++) {
      if (els[i].tagName !== 'IFRAME') continue;
      var r = els[i].getBoundingClientRect();
      if (r.width > 200 && r.height > 200 && visible(els[i])) return true;
    }
    return false;
  }

  showCover();
  var iv = setInterval(function () {
    var now = Date.now(), els = all(document, []);
    if (!coverGone && !document.getElementById('mv-apple-cover') && now - started < COVER_MS) showCover();
    if (dialogOpen(els)) { hideCover(); clearInterval(iv); return; }
    if (!coverGone && now - started > COVER_MS) hideCover();
    if (now - started > TOTAL_MS || (clicks >= MAX_CLICKS && now - lastClick > RETRY_MS)) { hideCover(); clearInterval(iv); return; }
    if (clicks < MAX_CLICKS && (clicks === 0 || now - lastClick > RETRY_MS)) {
      var btn = findButton(els);
      if (btn) { press(btn); clicks++; lastClick = now; }
    }
  }, 250);
})()
"""

private const val NO_ANIM_JS =
    """
(function () {
  if (location.hostname !== 'accounts.spotify.com') return; // hanya halaman login; jangan ubah web player
  if (document.getElementById('mv-noanim')) return;
  var st = document.createElement('style'); st.id = 'mv-noanim';
  st.textContent = '*,*::before,*::after{animation-duration:0s!important;animation-delay:0s!important;transition-duration:0s!important;transition-delay:0s!important}' +
    'html,body{height:100%!important;min-height:100%!important}' +
    '#__next{height:100%!important;min-height:100%!important}' +
    'main{position:relative!important;inset:auto!important;transform:none!important;height:auto!important;min-height:100%!important;overflow:visible!important;max-height:none!important}';
  (document.head || document.documentElement).appendChild(st);
})()
"""

/** Diagnostik sementara: teks halaman, elemen di tengah layar, dan kotak/tampilan tiap anak body. Mengembalikan satu string. */
private const val DIAG_JS =
    """
(function () {
  try {
    var b = document.body, out = [];
    function box(e) { var q = e.getBoundingClientRect(); return Math.round(q.width) + 'x' + Math.round(q.height); }
    out.push(location.host + location.pathname + ' len=' + (b ? b.innerText.length : -1) + ' win=' + innerWidth + 'x' + innerHeight + ' dvh=' + (window.CSS && CSS.supports('height', '100dvh')));
    out.push('html=' + box(document.documentElement) + ' body=' + (b ? box(b) : '?') + ' bh=' + (b ? getComputedStyle(b).height : '?') + ' ov=' + (b ? getComputedStyle(b).overflow : '?'));
    function walk(n, depth) {
      for (var i = 0; i < n.children.length && i < 3 && out.length < 16; i++) {
        var c = n.children[i], s = getComputedStyle(c);
        if (c.tagName === 'SCRIPT' || c.tagName === 'STYLE') continue;
        out.push(new Array(depth + 1).join('>') + c.tagName + ' ' + box(c) + ' h=' + s.height + ' ov=' + s.overflow + ' p=' + s.position + ' @' + Math.round(c.getBoundingClientRect().x) + ',' + Math.round(c.getBoundingClientRect().y) + ' t=' + s.top + ' b=' + s.bottom + ' tf=' + (s.transform === 'none' ? '-' : 'Y') + ' vis=' + s.visibility + ' op=' + s.opacity);
        if (depth < 4) walk(c, depth + 1);
      }
    }
    var root = document.getElementById('__next');
    if (root) walk(root, 0);
    return out.join('\n');
  } catch (e) { return 'diag err ' + e; }
})()
"""
internal const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

/** Isi respons maksimum yang diterima dari halaman (token asli jauh lebih kecil). */
internal const val MAX_PAYLOAD_CHARS = 16_384

/**
 * Jembatan JS -> Kotlin. JavaScript berjalan di utas lain, jadi dipindah ke utas utama. Jembatan terlihat oleh SEMUA
 * halaman yang dimuat di WebView ini (termasuk halaman login pihak ketiga), karena itu isinya hanya dipakai bila lolos
 * [SpotifyWebSession.parseTokenPayload]; selebihnya diabaikan. Tidak ada yang dibaca balik dari aplikasi ke halaman.
 */
internal class SpotifyTokenBridge(
    private val onPayload: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onTokenPayload(body: String?) {
        if (body == null || body.length > MAX_PAYLOAD_CHARS) return
        main.post { onPayload(body) }
    }
}

/**
 * Menangkap respons `https://open.spotify.com/api/token` yang diminta web player sendiri (fetch maupun XHR). Hanya
 * berjalan di `open.spotify.com`; tidak mengubah permintaan atau respons, hanya menyalin isi respons ke [SPOTIFY_BRIDGE].
 * Alamat dan bentuk respons [?]: bisa berubah kapan saja di sisi Spotify.
 */
internal const val TOKEN_HOOK_JS =
    """
(function () {
  if (window.__mvTokenHook || location.hostname !== 'open.spotify.com') return;
  window.__mvTokenHook = true;
  function isToken(u) {
    try { var a = new URL(u, location.href); return a.protocol === 'https:' && a.hostname === 'open.spotify.com' && a.pathname === '/api/token'; }
    catch (e) { return false; }
  }
  function report(b) { try { MvSpotify.onTokenPayload(b); } catch (e) {} }
  var f = window.fetch;
  if (f) {
    window.fetch = function (input, init) {
      var p = f.apply(this, arguments);
      try {
        var u = (typeof input === 'string') ? input : (input && input.url);
        if (isToken(u)) p.then(function (r) { try { r.clone().text().then(report, function () {}); } catch (e) {} }, function () {});
      } catch (e) {}
      return p;
    };
  }
  var open = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (m, u) { this.__mvTok = isToken(u); return open.apply(this, arguments); };
  var send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    if (this.__mvTok) { var x = this; x.addEventListener('load', function () { try { report(x.responseText); } catch (e) {} }); }
    return send.apply(this, arguments);
  };
})();
"""
