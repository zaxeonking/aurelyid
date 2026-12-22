package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import id.my.aurely.app.AurelyApp
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.together.TogetherStatus
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import id.my.aurely.app.BuildConfig
import id.my.aurely.app.firebase.AurelyFirebase
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Satu hubungan pertemanan dilihat dari akun ini. */
data class FriendLink(
    val pair: String,
    val fid: String,
    val name: String,
    val photo: String?,
    val accepted: Boolean,
    /** true = permintaan masuk yang menunggu jawabanmu. */
    val incoming: Boolean,
    val lastText: String,
    val lastFromMe: Boolean,
    val lastAtMs: Long,
    val deliveredAtMs: Long = 0L,
    val readAtMs: Long = 0L,
    val myDeliveredAtMs: Long = 0L,
    val myReadAtMs: Long = 0L,
    /** Lagu yang sedang didengar teman; kosong = tidak ada. */
    val playing: String = "",
    val playingAtMs: Long = 0L,
    val sharingMine: Boolean = false,
    val streak: Long = 0L,
    val streakDay: Long = 0L,
) {
    val unread: Boolean get() = accepted && !lastFromMe && lastAtMs > myReadAtMs
}

/** Akun hasil pencarian. [name] dan [username] bisa kosong (akun privat yang dicari lewat ID/username). */
data class Person(val fid: String, val username: String, val name: String, val photo: String?) {
    val label: String get() = name.ifBlank { if (username.isNotBlank()) "@$username" else fid }
}

data class MyProfile(val username: String?, val public: Boolean)

data class DirectMessage(
    val id: String,
    val mine: Boolean,
    val text: String,
    val atMs: Long,
    val kind: String = "",
    val ref: String = "",
)

/**
 * Pertemanan dan chat pribadi di Firestore (`friends`, `friends/{pair}/messages`, `blocks`; lihat firestore.rules).
 * Notifikasi (termasuk saat app tertutup) dikirim server Aurely lewat FCM setelah [ping]; lihat cloudflare/together/node/friends.js.
 */
object Friends {
    private const val TAG = "MvFriends"
    const val ROUTE_PREFIX = "aurely://friends/"

    /** Id-mu di chat publik (sekaligus kode teman); null = belum masuk akun. */
    val me = MutableStateFlow<String?>(null)
    val links = MutableStateFlow<List<FriendLink>>(emptyList())
    val blocked = MutableStateFlow<Map<String, String>>(emptyMap())
    val messages = MutableStateFlow<List<DirectMessage>>(emptyList())

    /** null = kalimat tidak ada galat. */
    val failed = MutableStateFlow(false)

    /** Halaman Teman: null = tertutup, "" = daftar, selain itu = fid lawan chat. */
    val screen = MutableStateFlow<String?>(null)

    private var started = false
    private var app: AurelyApp? = null
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    private const val PREFS = "mv_friends"
    private const val KEY_SHARE = "share_listening"
    private const val MAX_SHARE_FRIENDS = 50

    /** Bagikan "lagi dengerin apa" ke teman (bukan ke publik). Bawaan nyala. */
    val shareListening = MutableStateFlow(true)

    /** Kode room yang diminta digabungi (tombol Gabung); dikonsumsi AppRoot. */
    val joinRequest = MutableStateFlow<String?>(null)
    private var profileReg: ListenerRegistration? = null
    private val http by lazy { OkHttpClient() }

    /** Username dan publik/privat milikmu; null = belum dimuat. */
    val profile = MutableStateFlow<MyProfile?>(null)
    private var linksReg: ListenerRegistration? = null
    private var blocksReg: ListenerRegistration? = null
    private var chatReg: ListenerRegistration? = null
    private var chatFid: String? = null

    fun fidOf(uid: String): String =
        MessageDigest.getInstance("SHA-256").digest("pchat:$uid".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(12)

    fun isCode(raw: String): Boolean = raw.length == 12 && raw.all { it in '0'..'9' || it in 'a'..'f' }

    private fun pairOf(a: String, b: String) = if (a < b) "${a}_$b" else "${b}_$a"

    private fun doc(pair: String): DocumentReference = AurelyFirebase.firestore.collection("friends").document(pair)

    private fun blockDoc(owner: String, target: String) =
        AurelyFirebase.firestore.collection("blocks").document(owner).collection("list").document(target)

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext as AurelyApp
        shareListening.value = prefs()?.getBoolean(KEY_SHARE, true) ?: true
        runCatching { AurelyFirebase.auth.addAuthStateListener(::onAuth) }
        publishListening()
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setShareListening(on: Boolean) {
        shareListening.value = on
        prefs()?.edit()?.putBoolean(KEY_SHARE, on)?.apply()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun publishListening() {
        val host = app?.playbackHost ?: return
        val song =
            host.snapshot.map { snap ->
                val track = snap.state.currentTrack
                if (track == null || snap.state.status != PlaybackStatus.Playing) "" else "${track.title} - ${track.artistText}".take(200)
            }.distinctUntilChanged()
        val friends = links.map { list -> list.filter { it.accepted }.take(MAX_SHARE_FRIENDS).map { it.pair } }.distinctUntilChanged()
        scope.launch {
            val sent = HashMap<String, String>()
            combine(song, friends, shareListening) { s, f, on -> (if (on) s else "") to f }.collectLatest { (text, pairs) ->
                delay(3_000L)
                val mine = me.value ?: return@collectLatest
                for (pair in pairs) {
                    val stale = sent[pair] == null && links.value.any { it.pair == pair && it.sharingMine }
                    if (text.isEmpty() && sent[pair].isNullOrEmpty() && !stale) continue
                    val value: Any =
                        if (text.isEmpty()) FieldValue.delete() else mapOf("text" to text, "at" to FieldValue.serverTimestamp())
                    // Sengaja tanpa banner galat: ini pembaruan latar.
                    doc(pair).update("playing.$mine", value).addOnFailureListener { Log.w(TAG, "Listening status failed", it) }
                    sent[pair] = text
                }
            }
        }
    }

    private fun onAuth(auth: FirebaseAuth) {
        val fid = auth.currentUser?.uid?.let(::fidOf)
        if (fid == me.value) return
        linksReg?.remove()
        blocksReg?.remove()
        profileReg?.remove()
        profile.value = null
        closeChat()
        links.value = emptyList()
        blocked.value = emptyMap()
        // Hanya saat ganti/keluar akun: saat app baru dibuka, halaman yang diminta ketukan notifikasi harus tetap terbuka.
        if (me.value != null) screen.value = null
        me.value = fid
        app?.let { Collabs.onAccount(it, fid) }
        if (fid == null) return
        auth.currentUser?.uid?.let { uid -> db().collection("pushTargets").document(fid).set(mapOf("uid" to uid)).addOnFailureListener(::report) }
        profileReg =
            db().collection("handles").document(fid).addSnapshotListener { snap, error ->
                if (error != null) return@addSnapshotListener report(error)
                val next = MyProfile(snap?.getString("username"), snap?.getBoolean("public") == true)
                profile.value = next
                // Nama/foto akun bisa berubah: samakan entri publik.
                val username = next.username
                if (next.public && username != null) {
                    db().collection("directory").document(fid)
                        .set(mapOf("username" to username, "name" to myName(), "photo" to myPhoto()))
                        .addOnFailureListener(::report)
                }
            }
        linksReg =
            AurelyFirebase.firestore.collection("friends").whereArrayContains("members", fid)
                .addSnapshotListener { snap, error ->
                    if (error != null) return@addSnapshotListener report(error)
                    val list = snap?.documents?.mapNotNull { parse(it, fid) }.orEmpty().sortedByDescending { it.lastAtMs }
                    links.value = list
                    list.filter { it.unread && it.lastAtMs > it.myDeliveredAtMs }.forEach {
                        doc(it.pair).update("delivered.$fid", FieldValue.serverTimestamp())
                            .addOnFailureListener { e -> Log.w(TAG, "Delivered mark failed", e) }
                    }
                }
        blocksReg =
            AurelyFirebase.firestore.collection("blocks").document(fid).collection("list")
                .addSnapshotListener { snap, error ->
                    if (error != null) return@addSnapshotListener report(error)
                    blocked.value = snap?.documents?.associate { it.id to it.getString("name").orEmpty() }.orEmpty()
                }
    }

    private fun parse(d: DocumentSnapshot, mine: String): FriendLink? {
        val other = (d.get("members") as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it != mine } ?: return null
        val name = (d.get("names") as? Map<*, *>)?.get(other) as? String
        val photo = (d.get("photos") as? Map<*, *>)?.get(other) as? String
        val accepted = d.getString("status") == "accepted"
        return FriendLink(
            pair = d.id,
            fid = other,
            name = name?.takeIf { it.isNotBlank() } ?: other,
            photo = photo?.takeIf { it.startsWith("https://") },
            accepted = accepted,
            incoming = !accepted && d.getString("from") != mine,
            lastText = d.getString("lastText").orEmpty(),
            lastFromMe = d.getString("lastFrom") == mine,
            lastAtMs = timeOf(d, "lastAt"),
            deliveredAtMs = timeOf(d, "delivered.$other"),
            readAtMs = timeOf(d, "read.$other"),
            myDeliveredAtMs = timeOf(d, "delivered.$mine"),
            myReadAtMs = timeOf(d, "read.$mine"),
            playing = d.getString("playing.$other.text").orEmpty().take(200),
            playingAtMs = timeOf(d, "playing.$other.at"),
            sharingMine = d.get("playing.$mine") != null,
            streak = d.getLong("streak") ?: 0L,
            streakDay = d.getLong("streakDay") ?: 0L,
        )
    }

    private fun timeOf(d: DocumentSnapshot, field: String): Long =
        d.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

    fun markRead(link: FriendLink) {
        val mine = me.value ?: return
        if (!link.unread) return
        doc(link.pair)
            .update(mapOf("read.$mine" to FieldValue.serverTimestamp(), "delivered.$mine" to FieldValue.serverTimestamp()))
            .addOnFailureListener { Log.w(TAG, "Read mark failed", it) }
    }

    /** Dipanggil dari penerima push (app bisa sedang tertutup): pesan dari [fid] sudah sampai di HP ini. */
    fun markDelivered(fid: String) {
        if (!isCode(fid)) return
        runCatching {
            val mine = AurelyFirebase.auth.currentUser?.uid?.let(::fidOf) ?: return
            val task = doc(pairOf(mine, fid)).update("delivered.$mine", FieldValue.serverTimestamp())
            Tasks.await(task, 5, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "Delivered mark failed", it) }
    }

    private fun report(e: Exception) {
        Log.w(TAG, "Friend operation failed", e)
        failed.value = true
    }

    fun myName(): String {
        val user = AurelyFirebase.auth.currentUser
        return (user?.displayName?.takeIf { it.isNotBlank() } ?: user?.email?.substringBefore('@') ?: "Aurely User").take(80)
    }

    fun myPhoto(): String =
        AurelyFirebase.auth.currentUser?.photoUrl?.toString()?.takeIf { it.startsWith("https://") && it.length <= 500 }.orEmpty()

    fun request(fid: String, name: String, photo: String?) {
        val mine = me.value ?: return
        if (fid == mine || !isCode(fid) || links.value.any { it.fid == fid }) return
        failed.value = false
        doc(pairOf(mine, fid)).set(
            mapOf(
                "members" to listOf(mine, fid).sorted(),
                "from" to mine,
                "status" to "pending",
                "names" to mapOf(mine to myName(), fid to name.take(80)),
                "photos" to mapOf(mine to myPhoto(), fid to photo?.takeIf { it.length <= 500 }.orEmpty()),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).addOnSuccessListener { ping(fid) }.addOnFailureListener(::report)
    }

    fun accept(link: FriendLink) {
        val mine = me.value ?: return
        failed.value = false
        doc(link.pair).update(
            mapOf(
                "status" to "accepted",
                "names.$mine" to myName(),
                "photos.$mine" to myPhoto(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).addOnSuccessListener { ping(link.fid) }.addOnFailureListener(::report)
    }

    /** Tolak, batalkan, atau hapus teman. */
    fun remove(link: FriendLink) {
        failed.value = false
        doc(link.pair).delete().addOnFailureListener(::report)
    }

    fun block(fid: String, name: String) {
        val mine = me.value ?: return
        failed.value = false
        val batch = AurelyFirebase.firestore.batch()
        batch.set(blockDoc(mine, fid), mapOf("name" to name.take(80)))
        links.value.firstOrNull { it.fid == fid }?.let { batch.delete(doc(it.pair)) }
        batch.commit().addOnFailureListener(::report)
    }

    fun unblock(fid: String) {
        val mine = me.value ?: return
        blockDoc(mine, fid).delete().addOnFailureListener(::report)
    }

    fun openChat(link: FriendLink) {
        val mine = me.value ?: return
        closeChat()
        chatFid = link.fid
        chatReg =
            doc(link.pair).collection("messages").orderBy("at", Query.Direction.DESCENDING).limit(100)
                .addSnapshotListener { snap, error ->
                    if (error != null) return@addSnapshotListener report(error)
                    messages.value =
                        snap?.documents.orEmpty().map {
                            val at = it.getTimestamp("at", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            DirectMessage(
                                it.id,
                                it.getString("from") == mine,
                                it.getString("text").orEmpty(),
                                at?.toDate()?.time ?: 0L,
                                it.getString("kind").orEmpty(),
                                it.getString("ref").orEmpty(),
                            )
                        }.reversed()
                }
    }

    fun closeChat() {
        chatReg?.remove()
        chatReg = null
        chatFid = null
        messages.value = emptyList()
    }

    fun send(link: FriendLink, text: String): Boolean = post(link, text, "", "")

    /** Kirim lagu yang sedang dipilih di pemutar; false = tidak ada lagu yang bisa dikirim. */
    fun sendCurrentSong(link: FriendLink): Boolean {
        val track = app?.playbackHost?.snapshot?.value?.state?.currentTrack ?: return false
        val ref = encodeTrack(track) ?: return false
        return post(link, "\uD83C\uDFB5 ${track.title} - ${track.artistText}", "song", ref)
    }

    /** null = lagu lokal (hanya ada di HP ini) atau terlalu besar. */
    fun encodeTrack(track: Track): String? {
        if (track.externalUrl?.startsWith("local:") == true) return null
        return JSONObject()
            .put("id", track.id.value)
            .put("title", track.title.take(200))
            .put("artist", track.artistText.take(200))
            .put("album", track.album.take(200))
            .put("duration", track.durationSeconds ?: 0)
            .put("cover", track.coverUrl.orEmpty())
            .put("url", track.externalUrl.orEmpty())
            .put("isrc", track.isrc.orEmpty())
            .toString()
            .takeIf { it.length <= 1500 }
    }

    fun decodeTrack(ref: String): Track? =
        runCatching {
            val o = JSONObject(ref)
            Track(
                id = TrackId(o.getString("id")),
                title = o.getString("title"),
                artistText = o.optString("artist"),
                album = o.optString("album"),
                durationSeconds = o.optInt("duration").takeIf { it > 0 },
                coverUrl = o.optString("cover").takeIf { it.startsWith("https://") },
                externalUrl = o.optString("url").takeIf { it.isNotEmpty() && !it.startsWith("local:") },
                isrc = o.optString("isrc").takeIf { it.isNotEmpty() },
            )
        }.getOrNull()

    fun playSong(ref: String) {
        val track = decodeTrack(ref) ?: return
        app?.playbackHost?.dispatch(UserAction.PlayQueue(listOf(track), 0))
    }

    fun sendCollab(link: FriendLink, list: CollabList) {
        post(link, "Ngajak bikin playlist bareng: ${list.name}", "collab", list.id)
    }

    /** Streak chat: dihitung bila dua-duanya kirim minimal 1 pesan di hari yang sama. */
    private fun bumpStreak(link: FriendLink, mine: String) {
        val ref = doc(link.pair)
        AurelyFirebase.firestore.runTransaction { tx ->
            val d = tx.get(ref)
            val today = streakDay()
            if (d.getLong("act.$mine") != today) {
                val update = hashMapOf<String, Any>("act.$mine" to today)
                val last = d.getLong("streakDay") ?: 0L
                if (last != today && d.getLong("act.${link.fid}") == today) {
                    update["streak"] = if (last == today - 1) (d.getLong("streak") ?: 0L) + 1 else 1L
                    update["streakDay"] = today
                }
                tx.update(ref, update)
            }
            null
        }.addOnFailureListener { Log.w(TAG, "Streak failed", it) }
    }

    /** Ajak Dengar bareng: pakai room yang sedang diikuti, atau buat room privat baru. */
    fun invite(link: FriendLink) {
        val model = app?.togetherModel ?: return
        failed.value = false
        scope.launch {
            val current = model.status.value
            val code =
                if (current is TogetherStatus.InRoom) {
                    current.code
                } else {
                    if (!model.inSession) {
                        model.dismiss()
                        model.createRoom(false)
                    }
                    withTimeoutOrNull(20_000L) { model.status.filterIsInstance<TogetherStatus.InRoom>().first().code }
                }
            if (code == null) {
                failed.value = true
            } else {
                post(link, "Ngajak Dengar Bareng", "invite", code)
            }
        }
    }

    private fun post(link: FriendLink, text: String, kind: String, ref: String): Boolean {
        val mine = me.value ?: return false
        val body = text.trim().take(500)
        if (body.isEmpty()) return false
        failed.value = false
        val batch = AurelyFirebase.firestore.batch()
        batch.set(
            doc(link.pair).collection("messages").document(),
            buildMap<String, Any> {
                put("from", mine)
                put("text", body)
                put("at", FieldValue.serverTimestamp())
                if (kind.isNotEmpty()) {
                    put("kind", kind)
                    put("ref", ref)
                }
            },
        )
        batch.update(
            doc(link.pair),
            mapOf(
                "lastText" to body.take(120),
                "lastFrom" to mine,
                "lastAt" to FieldValue.serverTimestamp(),
                "lastKind" to kind,
                "lastRef" to if (kind == "invite") ref else "",
            ),
        )
        batch.commit().addOnSuccessListener {
            ping(link.fid)
            bumpStreak(link, mine)
        }.addOnFailureListener(::report)
        return true
    }

    // ---- Profil (username, publik/privat) dan cari teman ----

    private fun db() = AurelyFirebase.firestore

    fun isUsername(raw: String): Boolean = raw.length in 3..20 && raw.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' } && !isCode(raw)

    /** Simpan username dan publik/privat sekaligus. [done] = true bila tersimpan; false biasanya username sudah dipakai. */
    fun saveProfile(username: String, public: Boolean, done: (Boolean) -> Unit) {
        val mine = me.value ?: return done(false)
        if (!isUsername(username)) return done(false)
        val old = profile.value?.username
        val batch = db().batch()
        if (old != username) {
            batch.set(db().collection("usernames").document(username), mapOf("fid" to mine))
            if (old != null) batch.delete(db().collection("usernames").document(old))
        }
        batch.set(db().collection("handles").document(mine), mapOf("username" to username, "public" to public))
        val entry = db().collection("directory").document(mine)
        if (public) batch.set(entry, mapOf("username" to username, "name" to myName(), "photo" to myPhoto())) else batch.delete(entry)
        batch.commit().addOnSuccessListener { done(true) }.addOnFailureListener {
            Log.w(TAG, "Save profile failed", it)
            done(false)
        }
    }

    private fun personOf(d: DocumentSnapshot) =
        Person(
            fid = d.id,
            username = d.getString("username").orEmpty(),
            name = d.getString("name").orEmpty(),
            photo = d.getString("photo")?.takeIf { it.startsWith("https://") },
        )

    /**
     * Cari akun. Kosong = daftar akun publik; ID 12 karakter = orang itu; selain itu = awalan username di daftar publik, ditambah
     * username yang persis sama (akun privat hanya bisa ditemukan lewat username lengkap atau ID, dan tanpa nama/foto).
     */
    fun search(raw: String, done: (List<Person>) -> Unit) {
        val mine = me.value ?: return done(emptyList())
        val q = raw.trim().removePrefix("@").lowercase()
        val directory = db().collection("directory")
        val fail = { e: Exception ->
            report(e)
            done(emptyList())
        }
        if (isCode(q)) {
            directory.document(q).get().addOnSuccessListener {
                done(listOf(if (it.exists()) personOf(it) else Person(q, "", "", null)).filter { p -> p.fid != mine })
            }.addOnFailureListener(fail)
            return
        }
        var query: Query = directory.orderBy("username")
        if (q.isNotEmpty()) query = query.startAt(q).endAt(q + "\uf8ff")
        query.limit(30).get().addOnSuccessListener { snap ->
            val found = snap.documents.map(::personOf).filter { it.fid != mine }
            if (!isUsername(q) || found.any { it.username == q }) return@addOnSuccessListener done(found)
            db().collection("usernames").document(q).get().addOnSuccessListener { exact ->
                val fid = exact.getString("fid")
                done(if (fid == null || fid == mine) found else listOf(Person(fid, q, "", null)) + found)
            }.addOnFailureListener(fail)
        }.addOnFailureListener(fail)
    }

    /** Minta server mengirim notifikasi ke [fid] (isinya diambil server dari Firestore). Gagal = diam. */
    private fun ping(fid: String) {
        val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')
        if (base.isEmpty()) return
        AurelyFirebase.auth.currentUser?.getIdToken(false)?.addOnSuccessListener { result ->
            val token = result.token ?: return@addOnSuccessListener
            val request =
                Request.Builder()
                    .url("$base/v1/together/friends/notify")
                    .header("Authorization", "Bearer $token")
                    .post("{\"to\":\"$fid\"}".toRequestBody("application/json".toMediaType()))
                    .build()
            http.newCall(request).enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        Log.w(TAG, "Friend push failed", e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (!response.isSuccessful) Log.w(TAG, "Friend push rejected: ${response.code}")
                        response.close()
                    }
                },
            )
        }
    }
}
