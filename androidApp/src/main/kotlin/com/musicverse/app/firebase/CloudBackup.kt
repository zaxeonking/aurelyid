package com.musicverse.app.firebase

import com.google.firebase.auth.FirebaseAuth
import com.musicverse.app.ui.settings.CloudBackupGateway
import com.musicverse.app.ui.settings.CloudBackupInfo
import com.musicverse.app.ui.settings.CloudDownloadResult
import com.musicverse.app.ui.settings.CloudUploadResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.cloudBackupCreatedAtMs
import com.musicverse.shared.data.storage.parseIsoUtc
import com.musicverse.shared.data.storage.unwrapCloudBackup
import com.musicverse.shared.data.storage.wrapCloudBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Jawaban mentah Worker R2 (`/v1/backup`). */
internal class RawResponse(val code: Int, val body: String, val etag: String?)

/** Klien HTTP tipis untuk Worker R2. Token Firebase dikirim sebagai Bearer; uid/path ditentukan server. */
internal class CloudBackupClient(private val baseUrl: String) {
    val configured: Boolean get() = baseUrl.isNotBlank()

    private suspend fun call(
        method: String,
        idToken: String,
        body: String? = null,
        path: String = "/v1/backup",
    ): RawResponse =
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                conn.setRequestProperty("Authorization", "Bearer $idToken")
                if (body != null) {
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setFixedLengthStreamingMode(bytes.size)
                    conn.outputStream.use { it.write(bytes) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                RawResponse(code, text, conn.getHeaderField("ETag")?.trim('"'))
            } finally {
                conn.disconnect()
            }
        }

    suspend fun get(
        idToken: String,
        previous: Boolean = false,
    ) = call("GET", idToken, path = if (previous) "/v1/backup?slot=previous" else "/v1/backup")

    /** Waktu + ukuran dua slot (`latest`, `previous`). */
    suspend fun info(idToken: String) = call("GET", idToken, path = "/v1/backup/info")

    suspend fun post(
        idToken: String,
        body: String,
    ) = call("POST", idToken, body)

    suspend fun delete(idToken: String) = call("DELETE", idToken)
}

/**
 * Menyambung layar Cadangan ke Worker R2. HANYA untuk pengguna yang sudah masuk (token Firebase diperlukan; Worker menolak tanpa token).
 * - Cadangkan = GANTI: satu cadangan per akun (`backups/{uid}/latest.json`), cadangan lama otomatis tertimpa oleh yang baru.
 * - Pulihkan dari cloud = GABUNG lewat jalur pulihkan yang sama dengan berkas (tidak menimpa/menghapus data lokal).
 */
internal class FirebaseCloudBackupGateway(
    private val client: CloudBackupClient,
    private val auth: FirebaseAuth,
    private val clock: Clock,
) : CloudBackupGateway {
    override val configured: Boolean get() = client.configured

    /** ID token akun yang sedang masuk, atau null bila belum masuk. */
    private suspend fun currentToken(): String? = auth.currentUser?.getIdToken(false)?.await()?.token

    private fun isEmptyMarker(text: String): Boolean =
        runCatching { JSONObject(text).let { !it.has("format") && it.optBoolean("exists", true).not() } }.getOrDefault(false)

    override suspend fun upload(backupText: String): CloudUploadResult =
        try {
            val token = currentToken() ?: return CloudUploadResult.NeedLogin
            val wrapped =
                when (val w = wrapCloudBackup(backupText, clock.nowMs())) {
                    is Outcome.Ok -> w.value
                    is Outcome.Err -> return CloudUploadResult.Failed("wrap")
                }
            val res = client.post(token, wrapped)
            when (res.code) {
                201 -> CloudUploadResult.Ok(wrapped.toByteArray(Charsets.UTF_8).size)
                413 -> CloudUploadResult.TooLarge
                401 -> CloudUploadResult.NeedLogin
                else -> CloudUploadResult.Failed("HTTP ${res.code}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudUploadResult.Failed(e.javaClass.simpleName)
        }

    override suspend fun download(previous: Boolean): CloudDownloadResult =
        try {
            val token = currentToken() ?: return CloudDownloadResult.NeedLogin
            val res = client.get(token, previous)
            when {
                res.code == 401 -> CloudDownloadResult.NeedLogin
                res.code !in 200..299 -> CloudDownloadResult.Failed("HTTP ${res.code}")
                isEmptyMarker(res.body) -> CloudDownloadResult.None
                else ->
                    when (val u = unwrapCloudBackup(res.body)) {
                        is Outcome.Err -> CloudDownloadResult.Failed("format")
                        is Outcome.Ok -> CloudDownloadResult.Ok(u.value, cloudBackupCreatedAtMs(res.body))
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudDownloadResult.Failed(e.javaClass.simpleName)
        }

    override suspend fun info(): CloudBackupInfo? =
        try {
            val token = currentToken()
            val res = token?.let { client.info(it) }
            if (res == null || res.code !in 200..299) {
                null
            } else {
                val o = JSONObject(res.body)
                fun slot(name: String): Long? =
                    o.optJSONObject(name)?.optString("createdAt")?.takeIf { it.isNotBlank() }?.let { parseIsoUtc(it) ?: 0L }
                CloudBackupInfo(latestAtMs = slot("latest"), previousAtMs = slot("previous"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}
