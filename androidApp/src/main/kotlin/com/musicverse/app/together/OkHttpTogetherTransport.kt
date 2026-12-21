package com.musicverse.app.together

import com.musicverse.shared.together.CreateRoomResult
import com.musicverse.shared.together.CreatedRoom
import com.musicverse.shared.together.TOGETHER_MAX_MESSAGE_CHARS
import com.musicverse.shared.together.TogetherSocket
import com.musicverse.shared.together.TogetherSocketListener
import com.musicverse.shared.together.TogetherTransport
import com.musicverse.shared.together.normalizeRoomCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Transport Listen Together lewat OkHttp (tahap C, catatan bagian 4/8). Tanpa dependensi baru: OkHttp sudah ada di
 * androidApp (`coil-network-okhttp`). [baseUrl] = alamat Worker `musicverse-together` (`BuildConfig.TOGETHER_API_URL`,
 * `https://...`, tanpa garis miring penutup); kosong = fitur tidak aktif.
 *
 * Sambung ulang + backoff dikerjakan `TogetherController` (commonMain, bisa dites); transport ini hanya membuka satu
 * koneksi per [open]. Heartbeat = ping PROTOKOL WebSocket (OkHttp `pingInterval`): tidak dihitung kuota Cloudflare dan
 * tidak membangunkan Durable Object (catatan bagian 3).
 */
data class PublicTogetherRoom(
    val code: String,
    val title: String,
    val host: String,
    val listeners: Int,
    val coverUrl: String?,
    /** "Judul · Artis" saat host terakhir memperbarui direktori; tidak ikut berubah sampai pembaruan berikutnya. Null = belum ada. */
    val nowPlaying: String? = null,
)

class OkHttpTogetherTransport(
    baseUrl: String,
) : TogetherTransport {
    private val base = baseUrl.trim().trimEnd('/')

    override val isConfigured: Boolean = base.startsWith("https://")

    private val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // WebSocket: koneksi panjang, tenggang dari ping
            .writeTimeout(WRITE_TIMEOUT_S, TimeUnit.SECONDS)
            .pingInterval(PING_INTERVAL_S, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    override suspend fun createRoom(
        isPublic: Boolean,
        title: String,
        description: String,
        coverBase64: String,
        guestControl: Boolean,
        guestRequests: Boolean,
    ): CreateRoomResult {
        if (!isConfigured) return CreateRoomResult.Failed("unconfigured")
        return withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url("$base/v1/together/create")
                    .post(JSONObject().put("isPublic", isPublic).put("title", title.take(80)).put("description", description.take(240)).put("coverBase64", coverBase64).put("guestControl", guestControl).put("guestRequests", guestRequests).toString().toRequestBody(JSON_TYPE))
                    .build()
            try {
                client.newCall(request).execute().use { response -> parseCreate(response) }
            } catch (_: IOException) {
                CreateRoomResult.Failed("network")
            }
        }
    }

    private fun parseCreate(response: Response): CreateRoomResult {
        // `body` nullable di OkHttp 4, non-null di OkHttp 5: `?.` sah di keduanya (sama dengan OfflineCoverInterceptor).
        val body = response.body?.string().orEmpty().take(MAX_CREATE_BODY)
        if (response.code == 429) return CreateRoomResult.Failed("rate")
        if (response.code == 503) return CreateRoomResult.Failed("busy")
        if (!response.isSuccessful) return CreateRoomResult.Failed("bad_response")
        return try {
            val obj = JSONObject(body)
            val code = normalizeRoomCode(obj.optString("code"))
            val token = obj.optString("hostToken").takeIf { it.length in 16..256 }
            if (code == null || token == null) CreateRoomResult.Failed("bad_response") else CreateRoomResult.Ok(CreatedRoom(code, token))
        } catch (_: JSONException) {
            CreateRoomResult.Failed("bad_response")
        }
    }

    suspend fun fetchPublicRooms(): List<PublicTogetherRoom>? {
        if (!isConfigured) return null
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$base/v1/together/rooms").get().build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val body = response.body?.string().orEmpty().take(MAX_CREATE_BODY)
                    val rows = JSONObject(body).optJSONArray("rooms") ?: return@withContext null
                    buildList {
                        for (i in 0 until rows.length()) {
                            val row = rows.optJSONObject(i) ?: continue
                            val code = normalizeRoomCode(row.optString("code")) ?: continue
                            add(
                                PublicTogetherRoom(
                                    code = code,
                                    title = row.optString("title", "Dengar bersama").take(80),
                                    host = row.optString("host", "Host").take(24),
                                    listeners = row.optInt("listeners", 0).coerceIn(0, 8),
                                    coverUrl = row.optString("cover").takeIf { it.startsWith("https://") && it.length <= 2048 },
                                    nowPlaying = row.optString("nowPlaying").trim().takeIf { it.isNotEmpty() }?.take(120),
                                ),
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun open(
        code: String,
        listener: TogetherSocketListener,
    ): TogetherSocket = connect("$base/v1/together/ws?code=$code", listener)

    /** Chat PUBLIK: `wss://.../v1/together/pchat/ws`. Null = alamat Worker belum diisi (fitur tidak aktif di build ini). */
    override fun openPublicChat(listener: TogetherSocketListener): TogetherSocket? {
        if (!isConfigured) return null
        return connect("$base/v1/together/pchat/ws", listener)
    }

    private fun connect(
        url: String,
        listener: TogetherSocketListener,
    ): TogetherSocket {
        val socket = OkHttpSocket(listener)
        socket.ws = client.newWebSocket(Request.Builder().url(url).build(), socket.callback)
        return socket
    }

    /** Satu koneksi. Setelah [close] dari sisi kita, callback berikutnya dibuang (controller juga memakai generasi). */
    private class OkHttpSocket(
        private val listener: TogetherSocketListener,
    ) : TogetherSocket {
        @Volatile
        var ws: WebSocket? = null

        @Volatile
        private var closedByUs = false

        val callback =
            object : WebSocketListener() {
                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response,
                ) {
                    if (!closedByUs) listener.onOpen()
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    text: String,
                ) {
                    if (closedByUs || text.length > TOGETHER_MAX_MESSAGE_CHARS) return
                    listener.onMessage(text)
                }

                override fun onClosing(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    webSocket.close(code.takeIf { it in 1000..4999 && it != 1005 && it != 1006 } ?: 1000, null)
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    if (!closedByUs) listener.onClosed(code, reason)
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?,
                ) {
                    if (!closedByUs) listener.onFailure(t.message, response?.code)
                }
            }

        override fun send(text: String): Boolean {
            if (closedByUs || text.length > TOGETHER_MAX_MESSAGE_CHARS) return false
            return ws?.send(text) == true
        }

        override fun close(
            code: Int,
            reason: String,
        ) {
            if (closedByUs) return
            closedByUs = true
            ws?.close(code, reason.take(MAX_CLOSE_REASON))
        }
    }

    private companion object {
        val JSON_TYPE = "application/json".toMediaType()
        const val CONNECT_TIMEOUT_S = 10L
        const val WRITE_TIMEOUT_S = 10L
        const val PING_INTERVAL_S = 25L
        const val MAX_CREATE_BODY = 360 * 1024
        const val MAX_CLOSE_REASON = 100
    }
}
