package com.musicverse.shared.core.network

/**
 * Penyaring perubahan status daring: [emit] hanya dipanggil saat nilainya BERUBAH dari laporan sebelumnya.
 * `ConnectivityManager` mengirim banyak callback (tiap jaringan tersedia, kemampuan berubah) dengan arti yang sama;
 * mesin Fase 11 tidak perlu `NetworkChanged` berulang. [initial] = nilai yang sudah diketahui pendengar.
 * Satu thread (pemanggil mengalihkan ke thread utama dulu).
 */
class DistinctOnline(
    initial: Boolean,
    private val emit: (Boolean) -> Unit,
) {
    private var last = initial

    fun report(online: Boolean) {
        if (online == last) return
        last = online
        emit(online)
    }
}
