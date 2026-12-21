package com.musicverse.app.welcome

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Penanda "persiapan pertama selesai" yang dipantau layar [PreparingScreen]. Dua pekerjaan latar berjalan sejak proses
 * mulai (bukan sejak layar tampil), jadi sebagian besar sudah selesai saat pengguna membaca Selamat Datang.
 * "Selesai" = sudah dicoba, berhasil ATAU gagal (offline): kegagalan tidak boleh menahan pengguna.
 */
class StartupProgress {
    private val fontsFlow = MutableStateFlow(false)
    private val launchFlow = MutableStateFlow(false)
    private val configFlow = MutableStateFlow(false)
    private val revealedFlow = MutableStateFlow(false)
    private val splashFlow = MutableStateFlow(false)
    private val onboardingFlow = MutableStateFlow(false)

    /** Onboarding baru saja selesai di proses ini. Pengguna lama dicek lewat penanda tersimpan, bukan lewat ini. */
    val onboardingDone: StateFlow<Boolean> get() = onboardingFlow

    fun onboardingSettled() {
        onboardingFlow.value = true
    }

    /**
     * Splash sudah benar-benar hilang. Pada pemasangan baru / habis pembaruan, `MusicVerseApp` menunda SEMUA kerjaan berat
     * (database, impor data lama, konfigurasi, sinkron akun) sampai ini, supaya animasi splash tidak patah-patah.
     */
    val splashDone: StateFlow<Boolean> get() = splashFlow

    /** Konfigurasi (playlist, koleksi, riwayat, sesi akun, foto profil) sudah dimuat ke memori; gagal/lambat pun dihitung. */
    val config: StateFlow<Boolean> get() = configFlow

    /** Font runtime sudah dibaca dari cache atau diunduh (gagal pun dihitung; font dibundel jadi cadangan). */
    val fonts: StateFlow<Boolean> get() = fontsFlow

    /** Urutan peluncuran (impor data lama, rekonsiliasi unduhan, pemulihan antrean) selesai. */
    val launch: StateFlow<Boolean> get() = launchFlow

    /**
     * Layar pembuka (Selamat Datang / Menyiapkan) sudah selesai dan penutupnya habis memudar: aplikasi terlihat dan
     * tenang. Kerjaan latar yang tidak dibutuhkan frame pertama (jadwal WorkManager, cek podcast, dst.) menunggu ini
     * supaya tidak berebut CPU dengan pemanasan dan animasi masuk.
     */
    val revealed: StateFlow<Boolean> get() = revealedFlow

    fun fontsSettled() {
        fontsFlow.value = true
    }

    fun configSettled() {
        configFlow.value = true
    }

    fun launchSettled() {
        launchFlow.value = true
    }

    fun splashSettled() {
        splashFlow.value = true
    }

    fun revealSettled() {
        revealedFlow.value = true
    }
}
