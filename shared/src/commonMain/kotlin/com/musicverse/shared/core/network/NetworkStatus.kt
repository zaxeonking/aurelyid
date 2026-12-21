package com.musicverse.shared.core.network

/**
 * Status jaringan. Perilaku yang dipertahankan dari legacy (`NetWatch.isOnline`, `navigator.onLine`):
 * bila status TIDAK BISA ditentukan, jawabannya `true` (fail-open), agar unduhan/pemutaran tidak tertahan tanpa alasan.
 *
 * Implementasi Android: `androidNetworkStatus(context)` (ConnectivityManager + izin ACCESS_NETWORK_STATE, Fase 9.2),
 * dibangun di atas [ProbedNetworkStatus]. Versi reaktif (Flow) belum ada: `waitForOnline` memakai polling,
 * sama dengan legacy (`NetWatch.waitForNetwork`, 500 ms).
 */
interface NetworkStatus {
    fun isOnline(): Boolean
}

/** Fail-open eksplisit: dipakai bila belum ada implementasi platform, dan sebagai pengganti di tes. */
object AssumeOnline : NetworkStatus {
    override fun isOnline(): Boolean = true
}
