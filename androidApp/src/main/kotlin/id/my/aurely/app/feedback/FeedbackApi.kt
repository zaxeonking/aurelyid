package id.my.aurely.app.feedback

import id.my.aurely.app.BuildConfig
import id.my.aurely.app.firebase.AurelyFirebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

internal data class FeedbackItem(val at: Long, val message: String, val reply: String?)

internal enum class FeedbackResult { Sent, TooMany, Failed }

internal object FeedbackApi {
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')

    val available: Boolean get() = base.isNotEmpty()

    val signedIn: Boolean get() = AurelyFirebase.auth.currentUser != null

    private suspend fun idToken(): String? =
        suspendCancellableCoroutine { next ->
            val user = AurelyFirebase.auth.currentUser
            if (user == null) {
                next.resume(null)
            } else {
                user.getIdToken(false).addOnCompleteListener { next.resume(if (it.isSuccessful) it.result?.token else null) }
            }
        }

    suspend fun send(message: String, contact: String): FeedbackResult {
        val token = idToken()
        if (token == null && signedIn) return FeedbackResult.Failed
        val body =
            JSONObject()
                .put("source", "app")
                .put("version", BuildConfig.VERSION_NAME)
                .put("message", message)
                .put("contact", contact)
                .toString()
                .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$base/v1/together/feedback").post(body)
        if (token != null) request.header("Authorization", "Bearer $token")
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request.build()).execute().use { res ->
                    when {
                        res.isSuccessful -> FeedbackResult.Sent
                        res.code == 429 -> FeedbackResult.TooMany
                        else -> FeedbackResult.Failed
                    }
                }
            }.getOrDefault(FeedbackResult.Failed)
        }
    }

    suspend fun mine(): List<FeedbackItem>? {
        val token = idToken() ?: return null
        val request = Request.Builder().url("$base/v1/together/feedback/mine").header("Authorization", "Bearer $token").build()
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request).execute().use { res ->
                    check(res.isSuccessful)
                    val items = JSONObject(res.body!!.string()).getJSONArray("items")
                    List(items.length()) { index ->
                        val item = items.getJSONObject(index)
                        FeedbackItem(
                            at = item.getLong("at"),
                            message = item.getString("message"),
                            reply = if (item.isNull("reply")) null else item.getString("reply"),
                        )
                    }
                }
            }.getOrNull()
        }
    }
}
