package id.my.aurely.app.roles

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import id.my.aurely.app.BuildConfig
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.app.friends.Friends
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object Roles {
    private const val PREFS = "aurely_roles"
    private const val KEY_ADMIN = "admin"
    private const val KEY_COLLAB = "collaborator"
    private const val KEY_STATS = "stats"
    private const val REFRESH_MS = 5 * 60_000L

    val list = MutableStateFlow(RoleList())
    val myFid = MutableStateFlow<String?>(null)
    val boosts = MutableStateFlow(Boosts())

    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null

    @Volatile
    private var fetchedAt = 0L

    fun start(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        list.value =
            RoleList(
                store.getStringSet(KEY_ADMIN, emptySet())?.toSet().orEmpty(),
                store.getStringSet(KEY_COLLAB, emptySet())?.toSet().orEmpty(),
            )
        boosts.value = Boosts.parse(runCatching { JSONObject(store.getString(KEY_STATS, "{}")!!) }.getOrNull())
        refresh(force = true)
        runCatching {
            AurelyFirebase.auth.addAuthStateListener { auth ->
                myFid.value = auth.currentUser?.uid?.let(Friends::fidOf)
                refresh(force = true)
            }
        }
    }

    fun refresh(force: Boolean = false) {
        val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')
        val now = System.currentTimeMillis()
        if (base.isEmpty() || (!force && now - fetchedAt < REFRESH_MS)) return
        fetchedAt = now
        scope.launch { fetch("$base/v1/together/roles") }
    }

    private fun fetch(url: String) {
        val next =
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    check(res.isSuccessful)
                    val body = JSONObject(res.body!!.string())
                    val stats = body.optJSONObject(KEY_STATS)
                    RoleList(fids(body.getJSONArray(KEY_ADMIN)), fids(body.getJSONArray(KEY_COLLAB))) to stats
                }
            }.getOrNull()
        if (next == null) {
            fetchedAt = 0L
            return
        }
        val (roles, stats) = next
        list.value = roles
        boosts.value = Boosts.parse(stats)
        prefs?.edit()
            ?.putStringSet(KEY_ADMIN, roles.admin)
            ?.putStringSet(KEY_COLLAB, roles.collaborator)
            ?.putString(KEY_STATS, stats?.toString() ?: "{}")
            ?.apply()
    }

    private fun fids(array: JSONArray): Set<String> = List(array.length()) { array.getString(it) }.toSet()
}

@Composable
internal fun rememberRole(fid: String?): AccountRole? {
    val list by Roles.list.collectAsState()
    return list.of(fid)
}

@Composable
internal fun rememberMyRole(): AccountRole? {
    val fid by Roles.myFid.collectAsState()
    return rememberRole(fid)
}
