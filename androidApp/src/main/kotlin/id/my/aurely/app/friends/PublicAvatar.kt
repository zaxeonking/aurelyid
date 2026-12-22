package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.BuildConfig
import id.my.aurely.app.firebase.AurelyFirebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.coroutines.resume

private const val TAG = "PublicAvatar"
private const val PREFS = "mv_public_avatar"

private val client = OkHttpClient()

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

internal fun publicAvatarUrl(context: Context, uid: String): String? = prefs(context).getString("url_$uid", null)

private suspend fun idToken(): String? =
    suspendCancellableCoroutine { next ->
        val user = AurelyFirebase.auth.currentUser
        if (user == null) {
            next.resume(null)
        } else {
            user.getIdToken(false).addOnCompleteListener { next.resume(if (it.isSuccessful) it.result?.token else null) }
        }
    }

internal suspend fun syncPublicAvatar(app: AurelyApp, onChanged: (String?) -> Unit) {
    val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')
    if (base.isEmpty()) return
    val store = app.profileAvatarStore
    val account = app.accountAuthModel.ui.map { it.session?.userId }.distinctUntilChanged()
    combine(account, store.avatars) { uid, avatars -> uid to avatars }
        .map { (uid, avatars) -> Triple(uid, uid != null && uid in avatars, uid?.let { avatars[it] }) }
        .distinctUntilChanged()
        .collectLatest { (uid, loaded, local) ->
            if (uid == null) return@collectLatest
            if (!loaded) {
                store.load(uid)
                return@collectLatest
            }
            val saved = prefs(app)
            val sent = saved.getString("sent_$uid", null)
            if (local == sent) return@collectLatest
            repeat(3) {
                val done =
                    runCatching {
                        val token = idToken() ?: return@runCatching false
                        val copy = if (local != null) store.localCopy(uid) ?: return@runCatching false else null
                        val request = Request.Builder().url("$base/v1/avatar/p").header("Authorization", "Bearer $token")
                        if (copy != null) request.put(copy.first.toRequestBody(copy.second.toMediaType())) else request.delete()
                        val url =
                            withContext(Dispatchers.IO) {
                                client.newCall(request.build()).execute().use { res ->
                                    check(res.isSuccessful) { "HTTP ${res.code}" }
                                    if (copy != null) JSONObject(res.body!!.string()).getString("url") else null
                                }
                            }
                        saved.edit().putString("sent_$uid", local).putString("url_$uid", url).apply()
                        onChanged(url)
                        true
                    }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        Log.w(TAG, "Upload avatar failed", it)
                    }.getOrDefault(false)
                if (done) return@collectLatest
                delay(30_000)
            }
        }
}
