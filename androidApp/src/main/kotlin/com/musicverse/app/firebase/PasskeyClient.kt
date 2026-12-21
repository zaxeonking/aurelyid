package com.musicverse.app.firebase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Klien Worker untuk passkey (hapus akun tanpa login ulang Google). Semua panggilan memakai ID token Firebase di
 * `Authorization: Bearer`; Worker yang menentukan uid, membuat challenge, dan memeriksa tanda tangan. Opsi WebAuthn
 * (`options`) dan jawaban Credential Manager (`...ResponseJson`) dioper apa adanya, jadi klien tidak mengurus detail WebAuthn.
 * [baseUrl] kosong = Worker belum dipasang (BuildConfig.BACKUP_API_URL): passkey tidak tersedia, alur Google tetap dipakai.
 */
class PasskeyClient(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

    data class Status(val available: Boolean, val registered: Boolean)

    class HttpFailure(val code: Int, val error: String?) : IOException("Passkey: HTTP $code${error?.let { " ($it)" } ?: ""}")

    /** `available` = Worker sudah dikonfigurasi untuk passkey (origin + service account); `registered` = akun punya passkey. */
    suspend fun status(idToken: String): Status {
        val json = JSONObject(call("GET", "/v1/passkey/status", idToken).second)
        return Status(json.optBoolean("available"), json.optBoolean("registered"))
    }

    /** Opsi pembuatan passkey (JSON untuk CreatePublicKeyCredentialRequest). Worker menolak 403 `recent_login_required` bila login Google sudah lama. */
    suspend fun registerOptions(idToken: String): String =
        JSONObject(call("POST", "/v1/passkey/register/options", idToken, "{}").second).getJSONObject("options").toString()

    /** [registrationResponseJson] = `CreatePublicKeyCredentialResponse.registrationResponseJson`, dikirim apa adanya. */
    suspend fun register(idToken: String, registrationResponseJson: String) {
        call("POST", "/v1/passkey/register", idToken, registrationResponseJson)
    }

    /** Opsi tanda tangan untuk hapus akun; null = akun belum punya passkey. */
    suspend fun deleteOptions(idToken: String): String? =
        try {
            JSONObject(call("POST", "/v1/passkey/delete/options", idToken, "{}").second).getJSONObject("options").toString()
        } catch (e: HttpFailure) {
            if (e.code == 404) null else throw e
        }

    /** [authenticationResponseJson] = `PublicKeyCredential.authenticationResponseJson`. Mengembalikan tiket 5 menit untuk [deleteAccount]. */
    suspend fun verifyForDelete(idToken: String, authenticationResponseJson: String): String =
        JSONObject(call("POST", "/v1/passkey/delete/verify", idToken, authenticationResponseJson).second).getString("ticket")

    /** Worker menghapus data cloud + akun Firebase Auth + passkey. Aman diulang dengan tiket yang masih berlaku. */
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
