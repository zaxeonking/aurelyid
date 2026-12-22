package id.my.aurely.app.firebase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class CloudDataEraser(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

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
