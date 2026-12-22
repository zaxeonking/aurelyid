package id.my.aurely.app.feedback

import id.my.aurely.app.BuildConfig
import id.my.aurely.app.firebase.AurelyFirebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

internal data class OfficialMessage(val id: String, val at: Long, val fromAdmin: Boolean, val text: String)

internal enum class OfficialSend { Sent, TooMany, Blocked, Failed }

internal object OfficialChatApi {
    val open = MutableStateFlow(false)

    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')

    val available: Boolean get() = base.isNotEmpty()

    private suspend fun request(): Request.Builder? {
        val token =
            suspendCancellableCoroutine<String?> { next ->
                val user = AurelyFirebase.auth.currentUser
                if (user == null) {
                    next.resume(null)
                } else {
                    user.getIdToken(false).addOnCompleteListener { next.resume(if (it.isSuccessful) it.result?.token else null) }
                }
            } ?: return null
        return Request.Builder().url("$base/v1/together/official").header("Authorization", "Bearer $token")
    }

    suspend fun messages(): List<OfficialMessage>? {
        if (!available) return null
        val request = request()?.build() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request).execute().use { res ->
                    check(res.isSuccessful)
                    val items = JSONObject(res.body!!.string()).getJSONArray("items")
                    List(items.length()) { index ->
                        val item = items.getJSONObject(index)
                        OfficialMessage(
                            id = item.getString("id"),
                            at = item.getLong("at"),
                            fromAdmin = item.getString("from") == "admin",
                            text = item.getString("text"),
                        )
                    }
                }
            }.getOrNull()
        }
    }

    suspend fun send(text: String): OfficialSend {
        val body = JSONObject().put("text", text).toString().toRequestBody("application/json".toMediaType())
        val request = request()?.post(body)?.build() ?: return OfficialSend.Failed
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request).execute().use { res ->
                    when {
                        res.isSuccessful -> OfficialSend.Sent
                        res.code == 429 -> OfficialSend.TooMany
                        res.code == 403 -> OfficialSend.Blocked
                        else -> OfficialSend.Failed
                    }
                }
            }.getOrDefault(OfficialSend.Failed)
        }
    }
}
