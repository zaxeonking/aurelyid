package id.my.aurely.app.push

import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import id.my.aurely.app.BuildConfig
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.search.artistNameKey
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class PushRegistrar(
    private val app: AurelyApp,
    private val scope: CoroutineScope,
) {
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val installId: String
        get() =
            prefs.getString(KEY_INSTALL, null) ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(KEY_INSTALL, it).apply()
            }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        private set(v) = prefs.edit().putBoolean(KEY_ENABLED, v).apply()

    fun start() {
        PushNotifier.ensureChannels(app)
        if (!enabled) return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { onNewToken(it) }
            FirebaseMessaging.getInstance().subscribeToTopic(TOPIC_ANNOUNCEMENTS)
            AurelyFirebase.auth.addAuthStateListener { prefs.getString(KEY_TOKEN, null)?.let { sync(it, force = true) } }
        }
    }

    fun onNewToken(token: String) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
        if (enabled) sync(token, force = false)
    }

    fun setPushEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (on) {
                    FirebaseMessaging.getInstance().subscribeToTopic(TOPIC_ANNOUNCEMENTS).await()
                    FirebaseMessaging.getInstance().token.await().let { onNewToken(it) }
                    applyTopics()
                } else {
                    unregister()
                    FirebaseMessaging.getInstance().unsubscribeFromTopic(TOPIC_ANNOUNCEMENTS).await()
                    FirebaseMessaging.getInstance().deleteToken().await()
                    topicLock.withLock { prefs.edit().remove(KEY_TOPICS).apply() }
                    prefs.edit().remove(KEY_TOKEN).remove(KEY_LAST_SYNC).apply()
                }
            }
        }
    }

    @Volatile private var wantArtists: Set<String> = emptySet()
    @Volatile private var artistsLoaded = false
    @Volatile private var wantShares: Set<String> = prefs.getStringSet(KEY_WANT_SHARES, emptySet()).orEmpty().toSet()
    private val topicLock = Mutex()

    fun syncArtistTopics(names: List<String>) {
        artistsLoaded = true
        wantArtists = names.mapNotNull { artistTopicForName(it) }.distinct().take(MAX_ARTIST_TOPICS).toSet()
        if (!enabled) return
        scope.launch(Dispatchers.IO) { applyTopics() }
    }

    fun setShareFollowed(code: String, followed: Boolean) {
        val topic = shareTopic(code) ?: return
        wantShares = if (followed) (wantShares + topic).toList().takeLast(MAX_SHARE_TOPICS).toSet() else wantShares - topic
        prefs.edit().putStringSet(KEY_WANT_SHARES, wantShares).apply()
        if (!enabled) return
        scope.launch(Dispatchers.IO) { applyTopics() }
    }

    private suspend fun applyTopics() {
        topicLock.withLock {
            val fm = FirebaseMessaging.getInstance()
            val have = prefs.getStringSet(KEY_TOPICS, emptySet()).orEmpty().toMutableSet()
            val managed = { t: String -> t.startsWith("artist_") || t.startsWith("share_") }
            val want = wantArtists + wantShares
            val removable = have.filter(managed).filter { it !in want && (artistsLoaded || !it.startsWith("artist_")) }
            for (t in removable) {
                if (runCatching { fm.unsubscribeFromTopic(t).await() }.isSuccess) have.remove(t)
            }
            for (t in want.filter { it !in have }) {
                if (runCatching { fm.subscribeToTopic(t).await() }.isSuccess) have.add(t)
            }
            prefs.edit().putStringSet(KEY_TOPICS, have).apply()
        }
    }

    private fun sync(token: String, force: Boolean) {
        val uid = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()
        val key = "$token|${uid.orEmpty()}"
        val now = System.currentTimeMillis()
        val last = prefs.getString(KEY_LAST_SYNC, null)
        val lastAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        if (!force && last == key && now - lastAt < WEEK_MS) return
        if (force && last == key) return
        scope.launch(Dispatchers.IO) {
            val ok = uid == null || registerFirestore(uid, token)
            if (ok) prefs.edit().putString(KEY_LAST_SYNC, key).putLong(KEY_LAST_SYNC_AT, now).apply()
        }
    }

    private suspend fun registerFirestore(uid: String, token: String): Boolean =
        runCatching {
            AurelyFirebase.firestore.collection("users").document(uid)
                .collection("pushDevices").document(installId)
                .set(
                    mapOf(
                        "token" to token,
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "locale" to Locale.getDefault().toLanguageTag(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            true
        }.getOrDefault(false)

    private suspend fun unregister() {
        val uid = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull() ?: return
        runCatching {
            AurelyFirebase.firestore.collection("users").document(uid)
                .collection("pushDevices").document(installId).delete().await()
        }
    }

    companion object {
        const val TOPIC_ANNOUNCEMENTS = "announcements"
        private const val PREFS = "mv_push"
        private const val KEY_INSTALL = "install_id"
        private const val KEY_TOKEN = "token"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_TOPICS = "topics"
        private const val KEY_WANT_SHARES = "want_shares"
        private const val KEY_LAST_SYNC = "last_sync"
        const val MAX_ARTIST_TOPICS = 200
        const val MAX_SHARE_TOPICS = 100
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val WEEK_MS = 7L * 24 * 3600 * 1000

        fun artistTopicForName(name: String): String? {
            val key = artistNameKey(name)
            if (key.isEmpty()) return null
            if (key.length <= 80 && key.all { it in 'a'..'z' || it in '0'..'9' }) return "artist_$key"
            val hex = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            return "artist_x${hex.take(16)}"
        }

        fun shareTopic(code: String): String? =
            code.lowercase().takeIf { id.my.aurely.shared.share.isValidShareCode(it) && it.startsWith('a') }?.let { "share_$it" }
    }
}