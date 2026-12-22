package id.my.aurely.app.firebase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class PasskeyClient(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

    data class Status(val available: Boolean, val registered: Boolean)

    class HttpFailure(val code: Int, val error: String?) : IOException("Passkey: HTTP $code${error?.let { " ($it)" } ?: ""}")

    suspend fun status(idToken: String): Status {
        val json = JSONObject(call("GET", "/v1/passkey/status", idToken).second)
        return Status(json.optBoolean("available"), json.optBoolean("registered"))
    }

    suspend fun registerOptions(idToken: String): String =
        JSONObject(call("POST", "/v1/passkey/register/options", idToken, "{}").second).getJSONObject("options").toString()

    suspend fun register(idToken: String, registrationResponseJson: String) {
        call("POST", "/v1/passkey/register", idToken, registrationResponseJson)
    }

    suspend fun deleteOptions(idToken: String): String? =
        try {
            JSONObject(call("POST", "/v1/passkey/delete/options", idToken, "{}").second).getJSONObject("options").toString()
        } catch (e: HttpFailure) {
            if (e.code == 404) null else throw e
        }

    suspend fun verifyForDelete(idToken: String, authenticationResponseJson: String): String =
        JSONObject(call("POST", "/v1/passkey/delete/verify", idToken, authenticationResponseJson).second).getString("ticket")

    suspend fun deleteAccount(idToken: String, ticket: String) {
        call("DELETE", "/v1/account", idToken, headers = mapOf("X-Delete-Ticket" to ticket))
    }

    private suspend fun call(
        method: String,
        path: String,
        idToken: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (code !in 200..299) {
                    throw HttpFailure(code, runCatching { JSONObject(text).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() })
                }
                code to text
            } finally {
                conn.disconnect()
            }
        }
}
