package com.musicverse.shared.account.sync

import com.musicverse.shared.core.result.AppResult

/**
 * Penyimpanan dokumen milik akun yang sedang masuk (`users/{uid}/{koleksi}/{id}` di Firestore). Tipe nilai sengaja
 * polos (String, Long, Boolean) supaya `commonMain` bebas SDK. uid ditentukan implementasi dari sesi login, tidak pernah
 * dari pemanggil. Penulisan = gabung (field lain di dokumen tidak disentuh); tidak ada hapus (aditif, sama seperti V1).
 */
interface SyncDocStore {
    /** Semua dokumen di [collection]; kunci = id dokumen. Harus membaca dari SERVER (bukan cache) supaya merge tidak memakai data basi. */
    suspend fun list(collection: String): AppResult<Map<String, Map<String, Any>>>

    /** Satu dokumen, atau null bila belum ada. Sama: dari server. */
    suspend fun get(
        collection: String,
        id: String,
    ): AppResult<Map<String, Any>?>

    suspend fun set(
        collection: String,
        id: String,
        fields: Map<String, Any>,
    ): AppResult<Unit>
}
