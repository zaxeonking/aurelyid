package com.musicverse.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Layar penuh yang punya bilah atas sendiri (mis. layar masuk Akun) memanggil [MvHideShellHeader] supaya header
 * aplikasi (logo MusicVerse + pintasan) disembunyikan selama layar itu tampil. [MvAppShell] membaca [headerHidden].
 *
 * Memakai PENGHITUNG, bukan boolean: saat Crossfade (mis. layar masuk -> profil Akun) dua layar yang sama-sama
 * menyembunyikan header tampil bersamaan. Dengan boolean, onDispose layar lama (setelah memudar) menyalakan
 * header lagi padahal layar baru masih membutuhkannya.
 */
object MvChromeVisibility {
    private var hideCount by mutableIntStateOf(0)

    val headerHidden: Boolean get() = hideCount > 0

    /** Layar yang punya pemutar sendiri (mis. room Listen Together) menyembunyikan mini player/disc lewat [MvHideMiniPlayer]. */
    private var miniHideCount by mutableIntStateOf(0)

    val miniPlayerHidden: Boolean get() = miniHideCount > 0

    /** Layar yang ingin bottom nav tampil tanpa nama tab (hanya ikon + lensa pilihan), mis. room Listen Together, lewat [MvNavIconsOnly]. */
    private var iconsOnlyCount by mutableIntStateOf(0)

    val navIconsOnly: Boolean get() = iconsOnlyCount > 0

    /**
     * Layar non-Pengaturan yang ingin kerangka bergaya Pengaturan (HP): bilah nav menciut jadi satu tombol tab dan
     * mini player jadi disc di baris nav, lewat [MvSettingsLikeChrome]. Mis. halaman awal Listen Together (Buat/Gabung).
     */
    private var settingsLikeCount by mutableIntStateOf(0)

    val settingsLike: Boolean get() = settingsLikeCount > 0

    /** Layar yang menyembunyikan bilah nav bawah sepenuhnya (turun keluar layar seperti saat pemutar penuh dibuka), lewat [MvHideBottomNav]. */
    private var navHideCount by mutableIntStateOf(0)

    val navHidden: Boolean get() = navHideCount > 0

    internal fun acquireNavHide() { navHideCount++ }

    internal fun releaseNavHide() { if (navHideCount > 0) navHideCount-- }

    internal fun acquireSettingsLike() { settingsLikeCount++ }

    internal fun releaseSettingsLike() { if (settingsLikeCount > 0) settingsLikeCount-- }

    internal fun acquireIconsOnly() { iconsOnlyCount++ }

    internal fun releaseIconsOnly() { if (iconsOnlyCount > 0) iconsOnlyCount-- }

    internal fun acquireMini() { miniHideCount++ }

    internal fun releaseMini() { if (miniHideCount > 0) miniHideCount-- }

    internal fun acquire() { hideCount++ }

    internal fun release() { if (hideCount > 0) hideCount-- }
}

@Composable
fun MvHideShellHeader() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquire()
        onDispose { MvChromeVisibility.release() }
    }
}

/** Sembunyikan mini player/disc selama composable ini tampil (penghitung, aman untuk Crossfade antar-layar). */
@Composable
fun MvHideMiniPlayer() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireMini()
        onDispose { MvChromeVisibility.releaseMini() }
    }
}

/** Bottom nav tanpa nama tab (ikon + lensa pilihan saja) selama composable ini tampil (penghitung, aman untuk Crossfade antar-layar). */
@Composable
fun MvNavIconsOnly() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireIconsOnly()
        onDispose { MvChromeVisibility.releaseIconsOnly() }
    }
}

/** Kerangka bergaya Pengaturan (nav menciut + mini player jadi disc) selama composable ini tampil (penghitung, aman untuk Crossfade antar-layar). */
@Composable
fun MvSettingsLikeChrome() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireSettingsLike()
        onDispose { MvChromeVisibility.releaseSettingsLike() }
    }
}

/** Sembunyikan bilah nav bawah (HP) dengan animasi turun, dan isi halaman melebar ke bawah, selama composable ini tampil. */
@Composable
fun MvHideBottomNav() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireNavHide()
        onDispose { MvChromeVisibility.releaseNavHide() }
    }
}
