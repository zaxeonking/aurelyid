package id.my.aurely.app.together

import id.my.aurely.shared.together.CreateRoomResult
import id.my.aurely.shared.together.CreatedRoom
import id.my.aurely.shared.together.TOGETHER_MAX_MESSAGE_CHARS
import id.my.aurely.shared.together.TogetherSocket
import id.my.aurely.shared.together.TogetherSocketListener
import id.my.aurely.shared.together.TogetherTransport
import id.my.aurely.shared.together.normalizeRoomCode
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

data class PublicTogetherRoom(
    val code: String,
    val title: String,
    val host: String,
    val listeners: Int,
    val coverUrl: String?,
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
            .readTimeout(0, TimeUnit.SECONDS)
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
                                    listeners = row.optInt("listeners", 0).coerceIn(0, id.my.aurely.shared.together.TOGETHER_MAX_MEMBERS),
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

    /** true = room sudah tidak ada, false = masih ada, null = tidak bisa dicek (jaringan). */
    suspend fun isRoomGone(code: String): Boolean? {
        if (!isConfigured) return null
        val room = normalizeRoomCode(code) ?: return true
        val result = kotlinx.coroutines.CompletableDeferred<Boolean?>()
        val opened = java.util.concurrent.atomic.AtomicBoolean(false)
        // Server langsung mengirim "bad_code" untuk room yang tidak ada; room yang ada diam menunggu hello.
        val socket =
            client.newWebSocket(
                Request.Builder().url("$base/v1/together/ws?code=$room").build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        opened.set(true)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val o = runCatching { JSONObject(text) }.getOrNull()
                        result.complete(o?.optString("t") == "err" && o.optString("code") == "bad_code")
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        result.complete(if (reason == "bad_code") true else null)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        result.complete(null)
                    }
                },
            )
        return try {
            val answered = kotlinx.coroutines.withTimeoutOrNull(PROBE_TIMEOUT_MS) { listOf(result.await()) }
            if (answered != null) answered.first() else if (opened.get()) false else null
        } finally {
            socket.cancel()
        }
    }

    override fun open(
        code: String,
        listener: TogetherSocketListener,
    ): TogetherSocket = connect("$base/v1/together/ws?code=$code", listener)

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
        const val PROBE_TIMEOUT_MS = 4_000L
    }
}
