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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

internal data class AdminFeedback(
    val id: String,
    val at: Long,
    val uid: String?,
    val source: String,
    val version: String,
    val contact: String,
    val message: String,
    val reply: String?,
)

internal data class AdminThread(val uid: String, val last: OfficialMessage)

internal data class AdminResult(val code: Int, val data: JSONObject) {
    val ok: Boolean get() = code in 200..299
    val error: String get() = data.optString("error").ifEmpty { if (code == 0) "server tidak bisa dihubungi" else "HTTP $code" }
}

/** API admin yang sama dengan halaman web. Izin diperiksa server (ADMIN_UIDS), bukan oleh app. */
internal object AdminApi {
    private val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')

    val myUid: String? get() = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()

    private suspend fun call(path: String, body: JSONObject? = null): AdminResult {
        val failed = AdminResult(0, JSONObject())
        if (base.isEmpty()) return failed
        val token =
            suspendCancellableCoroutine<String?> { next ->
                val user = runCatching { AurelyFirebase.auth.currentUser }.getOrNull()
                if (user == null) {
                    next.resume(null)
                } else {
                    user.getIdToken(false).addOnCompleteListener { next.resume(if (it.isSuccessful) it.result?.token else null) }
                }
            } ?: return failed
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url("$base/v1/together/admin/$path").header("Authorization", "Bearer $token")
                if (body != null) request.post(body.toString().toRequestBody("application/json".toMediaType()))
                client.newCall(request.build()).execute().use { res ->
                    AdminResult(res.code, runCatching { JSONObject(res.body!!.string()) }.getOrDefault(JSONObject()))
                }
            }.getOrDefault(failed)
        }
    }

    suspend fun isAdmin(): Boolean = call("me").ok

    private fun <T> AdminResult.items(map: (JSONObject) -> T): List<T>? {
        if (!ok) return null
        return runCatching {
            val array = data.getJSONArray("items")
            List(array.length()) { map(array.getJSONObject(it)) }
        }.getOrNull()
    }

    private fun message(o: JSONObject) = OfficialMessage(o.getString("id"), o.getLong("at"), o.getString("from") == "admin", o.getString("text"))

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

    suspend fun feedback(): List<AdminFeedback>? =
        call("feedback").items {
            AdminFeedback(
                id = it.getString("id"),
                at = it.getLong("at"),
                uid = it.textOrNull("uid"),
                source = it.optString("source"),
                version = it.optString("version"),
                contact = it.optString("contact"),
                message = it.getString("message"),
                reply = it.textOrNull("reply"),
            )
        }

    suspend fun reply(id: String, text: String) = call("feedback/reply", JSONObject().put("id", id).put("reply", text))

    suspend fun delete(id: String) = call("feedback/delete", JSONObject().put("id", id))

    suspend fun threads(): List<AdminThread>? = call("chats").items { AdminThread(it.getString("uid"), message(it.getJSONObject("last"))) }

    suspend fun messages(uid: String): List<OfficialMessage>? = call("chats/messages?uid=${URLEncoder.encode(uid, "UTF-8")}").items(::message)

    suspend fun sendChat(uid: String, text: String) = call("chats/send", JSONObject().put("uid", uid).put("text", text))

    suspend fun boost(): AdminResult = call("boost")

    /** fid null = semua pengguna. */
    suspend fun setStats(fid: String?, values: Map<String, Int>) =
        call("boost/stats", JSONObject().put("fid", fid ?: JSONObject.NULL).put("values", JSONObject(values)))

    suspend fun setCollaborator(fid: String, on: Boolean) = call("boost/collaborator", JSONObject().put("fid", fid).put("on", on))

    /** uids null = semua pengguna. */
    suspend fun push(type: String, title: String, body: String, route: String, uids: List<String>?): AdminResult {
        val json = JSONObject().put("type", type).put("title", title).put("body", body).put("route", route)
        if (uids != null) json.put("uids", org.json.JSONArray(uids))
        return call("push", json)
    }
}
