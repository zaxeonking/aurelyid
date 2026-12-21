package com.musicverse.app.push

import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import com.musicverse.app.BuildConfig
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.firebase.MusicVerseFirebase
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.search.artistNameKey
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Mendaftarkan perangkat ke FCM dan mencatat tokennya di backend:
 *  - Supabase (proyek Guest/Share, RPC `register_push_device`): SEMUA perangkat, termasuk tamu tanpa akun.
 *  - Firestore `users/{uid}/pushDevices/{installId}`: hanya saat login Firebase, supaya push khusus akun bisa ditujukan.
 * Siaran (pengumuman) tidak butuh token tersimpan: perangkat berlangganan topik FCM [TOPIC_ANNOUNCEMENTS].
 * Semua langkah best-effort: gagal = diam dan dicoba lagi pada pembukaan app/pergantian akun berikutnya.
 */
class PushRegistrar(
    private val app: MusicVerseApp,
    private val scope: CoroutineScope,
) {
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Id acak per pemasangan (bukan id perangkat/iklan); hilang saat data app dihapus. */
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
            // Ganti akun (masuk/keluar) = catat ulang token untuk akun yang benar.
            MusicVerseFirebase.auth.addAuthStateListener { prefs.getString(KEY_TOKEN, null)?.let { sync(it, force = true) } }
        }
    }

    fun onNewToken(token: String) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
        if (enabled) sync(token, force = false)
    }

    /** Saklar utama (untuk layar Pengaturan): mati = hapus token, lepas topik, dan cabut catatan di server. */
    fun setPushEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (on) {
                    FirebaseMessaging.getInstance().subscribeToTopic(TOPIC_ANNOUNCEMENTS).await()
                    FirebaseMessaging.getInstance().token.await().let { onNewToken(it) }
                    applyTopics() // token baru belum punya langganan artis/playlist: pasang lagi dari keinginan terakhir
                } else {
                    unregister()
                    FirebaseMessaging.getInstance().unsubscribeFromTopic(TOPIC_ANNOUNCEMENTS).await()
                    FirebaseMessaging.getInstance().deleteToken().await() // menghapus semua langganan topik token lama
                    topicLock.withLock { prefs.edit().remove(KEY_TOPICS).apply() }
                    prefs.edit().remove(KEY_TOKEN).remove(KEY_LAST_SYNC).apply()
                }
            }
        }
    }

    /** Keinginan langganan terakhir (diisi [syncArtistTopics] / [setShareFollowed]); dipakai lagi saat push dinyalakan ulang. */
    @Volatile private var wantArtists: Set<String> = emptySet()
    @Volatile private var artistsLoaded = false
    @Volatile private var wantShares: Set<String> = prefs.getStringSet(KEY_WANT_SHARES, emptySet()).orEmpty().toSet()
    private val topicLock = Mutex()

    /**
     * Samakan langganan topik rilis artis dengan daftar artis yang diikuti ([names] = nama artis; kunci lintas sumber =
     * [artistNameKey]). Hanya selisihnya yang dikirim ke FCM; yang gagal (offline) tidak dicatat sehingga dicoba lagi pada
     * sinkron berikutnya. Maksimal [MAX_ARTIST_TOPICS] terbaru (urutan masuk = terbaru di depan).
     */
    fun syncArtistTopics(names: List<String>) {
        artistsLoaded = true
        wantArtists = names.mapNotNull { artistTopicForName(it) }.distinct().take(MAX_ARTIST_TOPICS).toSet()
        if (!enabled) return
        scope.launch(Dispatchers.IO) { applyTopics() }
    }

    /** Pembaruan playlist bagikan: penerima yang menyimpan playlist berlangganan topik `share_<kode>`. Hanya kode mode tanpa akun (`a...`). */
    fun setShareFollowed(code: String, followed: Boolean) {
        val topic = shareTopic(code) ?: return
        wantShares = if (followed) (wantShares + topic).toList().takeLast(MAX_SHARE_TOPICS).toSet() else wantShares - topic
        prefs.edit().putStringSet(KEY_WANT_SHARES, wantShares).apply()
        if (!enabled) return
        scope.launch(Dispatchers.IO) { applyTopics() }
    }

    /** Bandingkan keinginan vs yang sudah tercatat berlangganan, lalu berlangganan/berhenti untuk selisihnya. */
    private suspend fun applyTopics() {
        topicLock.withLock {
            val fm = FirebaseMessaging.getInstance()
            val have = prefs.getStringSet(KEY_TOPICS, emptySet()).orEmpty().toMutableSet()
            val managed = { t: String -> t.startsWith("artist_") || t.startsWith("share_") }
            val want = wantArtists + wantShares
            // Daftar artis belum dimuat = jangan berhenti berlangganan topik artis apa pun (daftar kosong sementara bukan "tidak mengikuti").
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
        val uid = runCatching { MusicVerseFirebase.auth.currentUser?.uid }.getOrNull()
        val key = "$token|${uid.orEmpty()}"
        val now = System.currentTimeMillis()
        val last = prefs.getString(KEY_LAST_SYNC, null)
        val lastAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        // Lewati bila token+akun sama dan baru dicatat (< 7 hari), kecuali dipaksa (ganti akun).
        if (!force && last == key && now - lastAt < WEEK_MS) return
        if (force && last == key) return
        scope.launch(Dispatchers.IO) {
            val okSb = registerSupabase(token)
            val okFs = if (uid == null) true else registerFirestore(uid, token)
            if (okSb && okFs) prefs.edit().putString(KEY_LAST_SYNC, key).putLong(KEY_LAST_SYNC_AT, now).apply()
        }
    }

    private suspend fun registerSupabase(token: String): Boolean {
        val url = BuildConfig.SUPABASE_SHARE_URL.trimEnd('/')
        val key = BuildConfig.SUPABASE_SHARE_KEY
        if (url.isEmpty() || key.isEmpty()) return true // belum dikonfigurasi = bukan galat
        val body =
            buildJsonObject {
                put("p_install_id", installId)
                put("p_token", token)
                put("p_locale", Locale.getDefault().toLanguageTag().take(16))
                put("p_app_version", BuildConfig.VERSION_NAME.take(32))
            }
        return app.apiHttp.postJson(
            url = "$url/rest/v1/rpc/register_push_device",
            jsonBody = body.toString(),
            timeoutMs = 15_000L,
            extraHeaders = mapOf("apikey" to key, "Accept" to "application/json"),
        ) is Outcome.Ok
    }

    private suspend fun registerFirestore(uid: String, token: String): Boolean =
        runCatching {
            MusicVerseFirebase.firestore.collection("users").document(uid)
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
        val url = BuildConfig.SUPABASE_SHARE_URL.trimEnd('/')
        val key = BuildConfig.SUPABASE_SHARE_KEY
        if (url.isNotEmpty() && key.isNotEmpty()) {
            app.apiHttp.postJson(
                url = "$url/rest/v1/rpc/unregister_push_device",
                jsonBody = buildJsonObject { put("p_install_id", installId) }.toString(),
                timeoutMs = 15_000L,
                extraHeaders = mapOf("apikey" to key, "Accept" to "application/json"),
            )
        }
        val uid = runCatching { MusicVerseFirebase.auth.currentUser?.uid }.getOrNull() ?: return
        runCatching {
            MusicVerseFirebase.firestore.collection("users").document(uid)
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

        /**
         * Topik rilis untuk satu artis berdasarkan NAMA (id berbeda antar Deezer/Spotify/YouTube Music; nama sama).
         * Kunci nama ASCII dipakai apa adanya (`artist_taylorswift`); nama non-ASCII (mis. Jepang) diubah jadi `artist_x<16 hex SHA-256>`
         * dari kunci UTF-8-nya, supaya selalu sah sebagai nama topik. Server mengirim ke topik yang sama (lihat PUSH-SETUP.md).
         */
        fun artistTopicForName(name: String): String? {
            val key = artistNameKey(name)
            if (key.isEmpty()) return null
            if (key.length <= 80 && key.all { it in 'a'..'z' || it in '0'..'9' }) return "artist_$key"
            val hex = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            return "artist_x${hex.take(16)}"
        }

        /** `share_<kode>`; hanya kode tanpa akun yang sah (10 karakter, awalan `a`) karena pemicu server ada di Supabase. */
        fun shareTopic(code: String): String? =
            code.lowercase().takeIf { com.musicverse.shared.share.isValidShareCode(it) && it.startsWith('a') }?.let { "share_$it" }
    }
}