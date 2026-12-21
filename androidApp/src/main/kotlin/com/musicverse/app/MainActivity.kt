package com.musicverse.app

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.LaunchedEffect
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.app.designsystem.MvRefreshRate
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.RouteCodec
import com.musicverse.shared.together.parseTogetherLink
import com.musicverse.shared.share.parseShareLink

class MainActivity : ComponentActivity() {
    /** Tautan/ketukan notifikasi yang menunggu dipakai komposisi (Fase 20); [AppRoot] mengosongkannya. */
    private var pendingLink by mutableStateOf<PendingLink?>(null)

    /** Fase 16.6: dialog izin audio untuk folder "Lokal"; hasilnya diteruskan ke `AudioPermissionRequester`. */
    private val audioPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            (application as MusicVerseApp).audioPermissionRequester.onResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Tepi-ke-tepi sebelum frame pertama; `MvAppShell` menyetel ulang gaya ikon bilah sistem mengikuti tema.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Layar penuh: bilah navigasi sistem disembunyikan (geser dari bawah untuk memunculkan sementara).
        com.musicverse.app.appearance.MvSystemBars.applyAppDefault(window)
        // Animasi 120 Hz: minta mode layar dengan refresh rate tertinggi sebelum frame pertama.
        MvRefreshRate.request(this)
        // Latar jendela = latar tema terakhir, supaya tema terang tidak diawali kedipan #121212 sebelum Compose tergambar
        // (legacy `applyThemeBackground`). Belum ada catatan (pembukaan pertama) = latar bawaan tema jendela.
        AppearancePrefs.savedBg(this)?.let { window.setBackgroundDrawable(ColorDrawable(it)) }
        // Setelah rotasi/pemulihan proses intent lama masih ada; jangan diproses ulang (state navigasi dipulihkan).
        if (savedInstanceState == null) pendingLink = linkFrom(intent)
        (application as MusicVerseApp).audioPermissionRequester.attach(audioPermission)
        // Fase 12.6: pulihkan antrean/posisi terakhir (paused, tanpa notifikasi) setelah proses mati atau app ditutup.
        setContent {
            // Pemulihan antrean menunggu splash selesai (habis pembaruan: database juga masih dibuat/dimigrasi).
            LaunchedEffect(Unit) {
                val app = application as MusicVerseApp
                // Juga di buka biasa (membangun pemutar di tengah splash bikin patah); ketukan notifikasi pemutar tidak menunggu.
                if (app.firstOpenForVersion || pendingLink?.openPlayer != true) app.startup.splashDone.first { it }
                app.playbackHost.restoreSession()
            }
            AppRoot(
                app = application as MusicVerseApp,
                pendingLink = pendingLink,
                onLinkConsumed = { pendingLink = null },
            )
        }
    }

    /** `singleTask`: tautan `musicverse://` atau ketukan notifikasi saat app sudah berjalan masuk lewat sini. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLink = linkFrom(intent)
        // Mengetuk tautan yang SAMA saat layarnya sudah terbuka tidak memicu pemuatan ulang di layar (kodenya tak berubah):
        // periksa ulang ke server dari sini supaya tautan yang sudah dicabut langsung ketahuan.
        (pendingLink?.route as? AppRoute.ImportShare)?.let { (application as MusicVerseApp).importShareModel.recheck(it.code) }
    }

    /**
     * Hanya `ACTION_VIEW` dengan skema `musicverse` yang diterjemahkan ke rute; jalur tak dikenal diabaikan (rute
     * hanya memilih layar, tidak memicu aksi apa pun). [EXTRA_OPEN_PLAYER] dari notifikasi pemutar.
     */
    private fun linkFrom(intent: Intent?): PendingLink? {
        if (intent == null) return null
        // Tautan bagikan https (App Links, `https://<domain>/p/<kode>`) tidak dikenal RouteCodec (hanya skema musicverse);
        // dikenali di sini lewat parseShareLink (host dibatasi ke situs MusicVerse). Hanya MEMBUKA layar impor.
        val togetherCode = if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let(::parseTogetherLink) else null
        val route =
            if (intent.action == Intent.ACTION_VIEW && togetherCode == null) {
                intent.dataString?.let { raw ->
                    parseShareLink(raw)?.let { AppRoute.ImportShare(it) } ?: RouteCodec.parse(raw)
                }
            } else {
                null
            }
        val openLyrics = intent.getBooleanExtra(EXTRA_OPEN_LYRICS, false)
        // Lirik hidup di dalam pemutar penuh, jadi meminta lirik = meminta pemutar penuh.
        val openPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false) || openLyrics
        return if (route == null && togetherCode == null && !openPlayer) null else PendingLink(route, openPlayer, openLyrics, togetherCode)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Mode layar bisa berubah (lipat/sambung monitor/penghemat daya): minta ulang tiap kembali tampil.
        MvRefreshRate.request(this)
    }

    /** Dialog, keyboard, layar izin, atau aplikasi lain bisa memunculkan lagi bilah navigasi: sembunyikan lagi saat kembali. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) com.musicverse.app.appearance.MvSystemBars.applyAppDefault(window)
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // Ganti ikon peluncur yang tertunda SETELAH aplikasi tak terlihat (penutupan oleh ROM tidak kelihatan pengguna).
        val status = (application as MusicVerseApp).playbackHost.snapshot.value.state.status
        val playing =
            status == com.musicverse.shared.domain.player.PlaybackStatus.Playing ||
                status == com.musicverse.shared.domain.player.PlaybackStatus.Loading ||
                status == com.musicverse.shared.domain.player.PlaybackStatus.Resolving
        com.musicverse.app.appearance.LauncherIcons(this).applyPending(playing)
    }

    override fun onDestroy() {
        (application as MusicVerseApp).sessionSnapshot.flushNow()
        (application as MusicVerseApp).audioPermissionRequester.detach()
        super.onDestroy()
    }

    companion object {
        /** Ekstra boolean pada intent peluncuran dari notifikasi pemutar: buka pemutar penuh. */
        const val EXTRA_OPEN_PLAYER = "com.musicverse.app.OPEN_PLAYER"

        /** Dari lirik melayang: buka pemutar penuh dengan panel lirik sudah terbuka. */
        const val EXTRA_OPEN_LYRICS = "com.musicverse.app.OPEN_LYRICS"

        /**
         * True selama Activity di layar (onResume..onPause). Ganti ikon peluncur hanya membuka-ulang aplikasi bila
         * sedang dilihat (legacy `MainActivity.foreground`, lihat `LauncherIcons`).
         */
        @Volatile
        var resumed: Boolean = false
            private set
    }
}
