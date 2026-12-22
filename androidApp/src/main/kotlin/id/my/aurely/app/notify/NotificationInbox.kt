package id.my.aurely.app.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import id.my.aurely.app.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Satu notifikasi yang pernah diterima. [uid] != null = hanya untuk akun itu. */
data class InboxItem(val key: String, val title: String, val body: String, val route: String?, val uid: String?, val atMs: Long)

/** Riwayat notifikasi di perangkat (maks. [MAX]), terbaru di atas. Dipakai halaman Notifikasi. */
object NotificationInbox {
    private const val PREFS = "mv_inbox"
    private const val KEY = "items"
    private const val MAX = 50
    private const val KEY_CLEARED = "cleared_at"
    private val state = MutableStateFlow<List<InboxItem>>(emptyList())
    const val EXTRA_KEY = "id.my.aurely.app.extra.NOTIFICATION_KEY"

    /** Halaman yang diminta: null = tertutup, "" = daftar, selain itu = detail entri dengan kunci tersebut. */
    val request = MutableStateFlow<String?>(null)

    /** Intent ketukan notifikasi sistem: buka app langsung di halaman detail. */
    fun detailIntent(context: Context, key: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction("id.my.aurely.app.NOTIFICATION_DETAIL")
            .putExtra(EXTRA_KEY, key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    @Synchronized
    fun items(context: Context): StateFlow<List<InboxItem>> {
        state.value = read(context)
        return state
    }

    /** [key] sama = entri lama diganti (mis. chat satu room, rilis yang sama). */
    @Synchronized
    fun add(context: Context, key: String, title: String, body: String, route: String?, uid: String? = null) {
        val item = InboxItem(key, title, body, route, uid, System.currentTimeMillis())
        write(context, (listOf(item) + read(context).filter { it.key != key }).take(MAX))
    }

    /** Pesan dihapus pengirim: entri [key] memakai [body] yang tersisa (null = buang), juga salinan dari bilah notifikasi. */
    @Synchronized
    fun retract(context: Context, key: String, body: String?, removed: Set<String>) {
        write(
            context,
            read(context).mapNotNull {
                when {
                    it.key == key -> body?.let { text -> it.copy(body = text) }
                    it.key.startsWith("bar:") && it.body in removed -> null
                    else -> it
                }
            },
        )
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().putLong(KEY_CLEARED, System.currentTimeMillis()).apply()
        write(context, emptyList())
    }

    /**
     * Tarik notifikasi Aurely yang masih ada di bilah notifikasi (mis. dari sebelum halaman ini ada). Yang menetap
     * (pemutar, unduhan berjalan) dilewati, begitu juga yang sudah tercatat atau lebih tua dari "Hapus semua".
     */
    @Synchronized
    fun importActive(context: Context) {
        val active = runCatching { context.getSystemService(NotificationManager::class.java).activeNotifications }.getOrNull() ?: return
        val clearedAt = prefs(context).getLong(KEY_CLEARED, 0L)
        val list = read(context).toMutableList()
        var changed = false
        for (s in active) {
            val n = s.notification
            if (s.isOngoing || s.postTime <= clearedAt) continue
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue
            val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: continue
            val body = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (list.any { it.title == title && it.body == body }) continue
            list += InboxItem("bar:${s.key}:${s.postTime}", title, body, null, null, s.postTime)
            changed = true
        }
        if (changed) write(context, list.sortedByDescending { it.atMs }.take(MAX))
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context): List<InboxItem> =
        runCatching {
            val a = JSONArray(prefs(context).getString(KEY, "[]"))
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                InboxItem(
                    o.getString("k"), o.getString("t"), o.optString("b"),
                    o.optString("r").ifEmpty { null }, o.optString("u").ifEmpty { null }, o.getLong("at"),
                )
            }
        }.getOrDefault(emptyList())

    private fun write(context: Context, list: List<InboxItem>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("k", it.key).put("t", it.title).put("b", it.body).put("r", it.route.orEmpty()).put("u", it.uid.orEmpty()).put("at", it.atMs))
        }
        prefs(context).edit().putString(KEY, a.toString()).apply()
        state.value = list
    }
}
