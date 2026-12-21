package com.musicverse.app.firebase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Meminta Worker R2 menghapus SEMUA objek milik akun (backup + avatar) lewat `DELETE /v1/account-data`.
 * Worker menentukan uid dari ID token Firebase; klien tidak bisa menyebut uid/path. Idempoten: tidak ada data = tetap sukses.
 * [baseUrl] kosong = Worker belum dipasang (BuildConfig.BACKUP_API_URL), tidak ada yang dihapus dan tidak ada galat.
 */
class CloudDataEraser(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

    /** Melempar [java.io.IOException] bila jaringan gagal atau Worker menjawab bukan 2xx. */
    suspend fun erase(idToken: String) {
        if (!configured) return
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl.trimEnd('/') + "/v1/account-data").openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "DELETE"
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                val code = conn.responseCode
                if (code !in 200..299) throw java.io.IOException("Cloud data deletion failed")
            } finally {
                conn.disconnect()
            }
        }
    }
}
