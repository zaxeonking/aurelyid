package com.musicverse.shared.sync

/**
 * Penyimpanan sesi login (cookie) per layanan. Kontrak keamanan:
 * - implementasi WAJIB mengenkripsi nilai (Android: Keystore, lihat `AndroidAccountSessionStore`);
 * - cookie TIDAK BOLEH masuk SQLDelight, log, [com.musicverse.shared.core.error.MvError], atau cadangan berkas.
 */
interface AccountSessionStore {
    suspend fun cookie(provider: SyncProvider): String?

    suspend fun save(
        provider: SyncProvider,
        cookie: String,
    )

    suspend fun clear(provider: SyncProvider)
}

/** Sumber token akses Spotify. Cara memperolehnya (PKCE ber-Client-ID sendiri / sesi web) = urusan implementasi. */
interface SpotifyTokenSource {
    suspend fun accessToken(): com.musicverse.shared.core.result.AppResult<String>

    /** Client ID pemilik token (sesi web: dibaca dari respons `/api/token`). Null = tidak diketahui / tidak relevan. */
    suspend fun clientId(): String? = null

    /**
     * Layanan menolak [accessToken] (401) padahal jam lokal menganggapnya masih hidup (jam bergeser / dicabut lebih awal).
     * Sumber yang bisa menyegarkan diam-diam menandainya habis supaya [accessToken] berikutnya mengambil yang baru.
     * Default: tidak melakukan apa pun.
     */
    suspend fun rejected(accessToken: String) {}
}

/** Hash SHA-1 heksadesimal (huruf kecil); commonMain tidak punya kripto, jadi disuntik per platform. */
fun interface Sha1Hex {
    fun hex(input: String): String
}
