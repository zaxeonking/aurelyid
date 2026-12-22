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
import com.google.firebase.firestore.Source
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
    /** Kapan teman terakhir memberi tanda sedang mengetik; 0 = tidak. */
    val typingAtMs: Long = 0L,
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
) {
    /** Balasan hanya pada pesan teks biasa ([kind] kosong); isinya dititipkan di [ref] supaya rules tidak berubah. */
    val reply: ReplyTo? by lazy {
        if (kind.isNotEmpty() || ref.isEmpty()) {
            null
        } else {
            runCatching {
                val o = JSONObject(ref)
                ReplyTo(o.getString("mid"), o.getString("from"), o.getString("text"))
            }.getOrNull()
        }
    }
}

/** Kutipan pesan yang dibalas: id pesan, pengirim aslinya, dan potongan teksnya. */
data class ReplyTo(val mid: String, val from: String, val text: String)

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

    const val LINK_BASE = "https://aurely.my.id/f/"

    /** ID dari tautan teman (isi QR); null = bukan tautan teman. */
    fun parseLink(raw: String): String? {
        val text = raw.trim().substringBefore('?').substringBefore('#').trimEnd('/')
        val id =
            when {
                text.startsWith(LINK_BASE) -> text.removePrefix(LINK_BASE)
                text.startsWith("aurely://f/") -> text.removePrefix("aurely://f/")
                else -> return null
            }
        return id.takeIf(::isCode)
    }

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
        pinned.value = prefs()?.getStringSet(KEY_PINNED, emptySet())?.toSet().orEmpty()
        muted.value = prefs()?.getStringSet(KEY_MUTED, emptySet())?.toSet().orEmpty()
        runCatching { AurelyFirebase.auth.addAuthStateListener(::onAuth) }
        publishListening()
        app?.let { a -> scope.launch { syncOwnProfile(a) } }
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
        db().collection("handles").document(fid).get(Source.SERVER)
            .addOnSuccessListener { if (it.getString("username") == null && me.value == fid) claimUsername(usernameChoices(fid)) }
            .addOnFailureListener { Log.w(TAG, "Username check failed", it) }
        profileReg =
            db().collection("handles").document(fid).addSnapshotListener { snap, error ->
                if (error != null) return@addSnapshotListener report(error)
                val next = MyProfile(snap?.getString("username"), snap?.getBoolean("public") == true)
                profile.value = next
                // Nama/foto akun bisa berubah: samakan entri publik.
                val username = next.username
                if (username != null && snap?.metadata?.hasPendingWrites() != true) {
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
            typingAtMs = timeOf(d, "typing.$other"),
            sharingMine = d.get("playing.$mine") != null,
            streak = d.getLong("streak") ?: 0L,
            streakDay = d.getLong("streakDay") ?: 0L,
        )
    }

    private fun timeOf(d: DocumentSnapshot, field: String): Long =
        d.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

    fun markRead(link: FriendLink) {
        val mine = me.value ?: return
        app?.let { id.my.aurely.app.push.ChatNotification.dismiss(it, link.fid) }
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

    /** Nama dan foto teman untuk notifikasi. Memblokir: panggil di thread latar (juga fungsi di bawahnya). */
    fun senderInfo(fid: String): Pair<String?, String?> =
        runCatching {
            val d = Tasks.await(AurelyFirebase.firestore.collection("directory").document(fid).get(), 4, TimeUnit.SECONDS)
            d.getString("name")?.takeIf { it.isNotBlank() } to d.getString("photo")?.takeIf { it.startsWith("https://") }
        }.getOrDefault(null to null)

    /** Pesan dari [fid] yang belum dibaca (id, isi, waktu), urut lama ke baru. */
    fun unreadFrom(fid: String): List<Triple<String, String, Long>> {
        if (!isCode(fid)) return emptyList()
        return runCatching {
            val mine = AurelyFirebase.auth.currentUser?.uid?.let(::fidOf) ?: return emptyList()
            val chat = doc(pairOf(mine, fid))
            val read = timeOf(Tasks.await(chat.get(), 4, TimeUnit.SECONDS), "read.$mine")
            val task = chat.collection("messages").orderBy("at", Query.Direction.DESCENDING).limit(8).get()
            Tasks.await(task, 4, TimeUnit.SECONDS).documents
                .filter { it.getString("from") == fid && timeOf(it, "at") > read }
                .map { Triple(it.id, it.getString("text").orEmpty().take(200), timeOf(it, "at")) }
                .reversed()
        }.onFailure { Log.w(TAG, "Unread messages failed", it) }.getOrDefault(emptyList())
    }

    fun markReadFromNotification(fid: String) {
        if (!isCode(fid)) return
        runCatching {
            val mine = AurelyFirebase.auth.currentUser?.uid?.let(::fidOf) ?: return
            val task =
                doc(pairOf(mine, fid))
                    .update(mapOf("read.$mine" to FieldValue.serverTimestamp(), "delivered.$mine" to FieldValue.serverTimestamp()))
            Tasks.await(task, 5, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "Read mark failed", it) }
    }

    fun muteFromNotification(context: Context, fid: String) {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = store.getStringSet(KEY_MUTED, emptySet()).orEmpty() + fid
        store.edit().putStringSet(KEY_MUTED, next).apply()
        muted.value = next
    }

    /**
     * Balasan dari notifikasi (app bisa sedang tertutup, jadi tidak memakai [me] atau [links]). Memblokir.
     * true = sudah sampai di server.
     */
    fun replyFromNotification(fid: String, text: String): Boolean {
        val body = text.trim().take(500)
        if (!isCode(fid) || body.isEmpty()) return false
        return runCatching {
            val mine = AurelyFirebase.auth.currentUser?.uid?.let(::fidOf) ?: return false
            val pair = pairOf(mine, fid)
            val batch = AurelyFirebase.firestore.batch()
            batch.set(
                doc(pair).collection("messages").document(),
                buildMap<String, Any> {
                    put("from", mine)
                    put("text", body)
                    put("at", FieldValue.serverTimestamp())
                },
            )
            batch.update(
                doc(pair),
                mapOf(
                    "lastText" to body.take(120),
                    "lastFrom" to mine,
                    "lastAt" to FieldValue.serverTimestamp(),
                    "lastKind" to "",
                    "lastRef" to "",
                    "read.$mine" to FieldValue.serverTimestamp(),
                    "delivered.$mine" to FieldValue.serverTimestamp(),
                ),
            )
            Tasks.await(batch.commit(), 7, TimeUnit.SECONDS)
            ping(fid)
            bumpStreak(FriendLink(pair, fid, fid, null, true, false, body, true, 0L), mine)
            true
        }.onFailure { Log.w(TAG, "Notification reply failed", it) }.getOrDefault(false)
    }

    private fun report(e: Exception) {
        Log.w(TAG, "Friend operation failed", e)
        failed.value = true
    }

    fun myName(): String {
        val user = AurelyFirebase.auth.currentUser
        return (user?.displayName?.takeIf { it.isNotBlank() } ?: profile.value?.username ?: "Aurely User").take(80)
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

    fun reject(link: FriendLink) {
        failed.value = false
        doc(link.pair).delete().addOnSuccessListener { ping(link.fid) }.addOnFailureListener(::report)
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

    /** Tanda "sedang mengetik" di dokumen pertemanan. Gagal = diam (hanya hiasan). */
    fun setTyping(link: FriendLink, on: Boolean) {
        val mine = me.value ?: return
        doc(link.pair).update("typing.$mine", if (on) FieldValue.serverTimestamp() else FieldValue.delete())
            .addOnFailureListener { Log.w(TAG, "Typing status failed", it) }
    }

    fun closeChat() {
        chatReg?.remove()
        chatReg = null
        chatFid = null
        messages.value = emptyList()
    }

    /** "Hapus untuk saya": ID pesan yang disembunyikan per pasangan, di HP ini saja. */
    val hidden = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    fun loadHidden(pair: String) {
        hidden.value = hidden.value + (pair to prefs()?.getStringSet("hidden_$pair", emptySet())?.toSet().orEmpty())
    }

    /** true = pesan terakhir di daftar chat sudah dihapus untuk saya. */
    fun lastHidden(link: FriendLink): Boolean = link.lastAtMs > 0 && prefs()?.getLong("hidden_last_${link.pair}", 0L) == link.lastAtMs

    fun deleteForMe(link: FriendLink, message: DirectMessage) {
        val next = hidden.value[link.pair].orEmpty() + message.id
        hidden.value = hidden.value + (link.pair to next)
        val edit = prefs()?.edit()?.putStringSet("hidden_${link.pair}", next)
        if (messages.value.lastOrNull()?.id == message.id) edit?.putLong("hidden_last_${link.pair}", link.lastAtMs)
        edit?.apply()
    }

    /** "Hapus untuk semua" hanya berlaku selama ini sejak terkirim (firestore.rules menegakkannya dengan jam server). */
    const val DELETE_ALL_WINDOW_MS = 3 * 60_000L

    private val quoteRef = Regex("""^\{"mid":"[A-Za-z0-9]{1,40}","from":"[0-9a-f]{12}","text":.*\}$""", RegexOption.DOT_MATCHES_ALL)

    /**
     * "Hapus untuk semua": hanya pesan sendiri yang belum lewat [DELETE_ALL_WINDOW_MS]. Sekaligus mengosongkan teks
     * kutipan di balasan yang mengutipnya, lalu meminta server mencabut notifikasinya di HP teman.
     * [placeholder] jadi cuplikan di daftar chat bila itu pesan terakhir.
     */
    fun deleteForAll(link: FriendLink, message: DirectMessage, placeholder: String) {
        if (!message.mine || System.currentTimeMillis() - message.atMs >= DELETE_ALL_WINDOW_MS) return
        failed.value = false
        val chat = doc(link.pair)
        // Satu batch: kalau server menolak (mis. sudah lewat batas), tidak ada yang berubah sebagian.
        val batch = AurelyFirebase.firestore.batch()
        batch.delete(chat.collection("messages").document(message.id))
        messages.value
            .filter { it.id != message.id && it.reply?.mid == message.id && quoteRef.matches(it.ref) }
            .take(15) // rules membatasi jumlah pemeriksaan dalam satu batch
            .forEach {
                batch.update(chat.collection("messages").document(it.id), "ref", it.ref.substringBefore(",\"text\":") + ",\"text\":\"\"}")
            }
        if (messages.value.lastOrNull()?.id == message.id) {
            // Waktu (lastAt) sengaja tidak diubah: tidak menaikkan chat atau menandainya belum dibaca lagi.
            batch.update(chat, mapOf("lastText" to placeholder, "lastKind" to "", "lastRef" to ""))
        }
        batch.commit()
            .addOnSuccessListener { retract(link.fid, message) }
            .addOnFailureListener(::report)
    }

    fun send(link: FriendLink, text: String, replyTo: DirectMessage? = null): Boolean {
        val quote =
            replyTo?.let {
                JSONObject()
                    .put("mid", it.id)
                    .put("from", if (it.mine) me.value.orEmpty() else link.fid)
                    .put("text", it.text.take(120))
                    .toString()
            }
        return post(link, text, "", quote.orEmpty())
    }

    /** Kirim lagu yang sedang dipilih di pemutar; false = tidak ada lagu yang bisa dikirim. */
    fun sendTrack(link: FriendLink, track: Track): Boolean {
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
                if (kind.isNotEmpty()) put("kind", kind)
                if (ref.isNotEmpty()) put("ref", ref)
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

    /** Simpan username; semua akun tampil di Cari teman. [done] = true bila tersimpan; false biasanya username sudah dipakai. */
    fun saveProfile(username: String, done: (Boolean) -> Unit) {
        val mine = me.value ?: return done(false)
        if (!isUsername(username)) return done(false)
        val old = profile.value?.username
        val batch = db().batch()
        if (old != username) {
            batch.set(db().collection("usernames").document(username), mapOf("fid" to mine))
            if (old != null) batch.delete(db().collection("usernames").document(old))
        }
        batch.set(db().collection("handles").document(mine), mapOf("username" to username, "public" to true))
        val entry = db().collection("directory").document(mine)
        batch.set(entry, mapOf("username" to username, "name" to myName(), "photo" to myPhoto()))
        batch.commit().addOnSuccessListener { done(true) }.addOnFailureListener {
            Log.w(TAG, "Save profile failed", it)
            done(false)
        }
    }

    /** Username publik [fid] yang benar-benar bisa dicari. Null = belum punya, akun privat, atau gagal dibaca. */
    fun publicUsername(fid: String, done: (String?) -> Unit) {
        db().collection("directory").document(fid).get()
            .addOnSuccessListener { done(shownUsername(fid, it.getString("username"))) }
            .addOnFailureListener { done(null) }
    }

    /** Pin (per pasangan) dan mute (per ID teman), disimpan di HP ini saja. */
    val pinned = MutableStateFlow<Set<String>>(emptySet())
    val muted = MutableStateFlow<Set<String>>(emptySet())
    private const val KEY_PINNED = "pinned"
    private const val KEY_MUTED = "muted"

    fun togglePin(pair: String) = toggle(pinned, KEY_PINNED, pair)

    fun toggleMute(fid: String) = toggle(muted, KEY_MUTED, fid)

    private fun toggle(flow: MutableStateFlow<Set<String>>, key: String, value: String) {
        val next = if (value in flow.value) flow.value - value else flow.value + value
        flow.value = next
        prefs()?.edit()?.putStringSet(key, next)?.apply()
    }

    /** Untuk penerima push, yang bisa jalan sebelum [start]. */
    fun isMuted(context: Context, fid: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_MUTED, emptySet())?.contains(fid) == true

    /** Batas "Clear chat" per pasangan: pesan sampai waktu ini disembunyikan di HP ini saja. */
    val cleared = MutableStateFlow<Map<String, Long>>(emptyMap())

    fun loadCleared(pair: String) {
        val at = prefs()?.getLong("clear_$pair", 0L) ?: 0L
        if (at > 0L) cleared.value = cleared.value + (pair to at)
    }

    fun clearChat(link: FriendLink) {
        // Pakai waktu pesan terakhir, bukan jam HP, supaya jam yang meleset tidak menyembunyikan pesan baru.
        val at = maxOf(link.lastAtMs, messages.value.takeIf { chatFid == link.fid }?.maxOfOrNull { it.atMs } ?: 0L)
        prefs()?.edit()?.putLong("clear_${link.pair}", at)?.apply()
        cleared.value = cleared.value + (link.pair to at)
    }

    /** Poin gelar untuk ditampilkan di chat teman. Gagal (mis. rules belum diperbarui) cukup dicatat. */
    fun publishPoints(points: Int) {
        val mine = me.value ?: return
        db().collection("directory").document(mine).update("points", points)
            .addOnFailureListener { Log.w(TAG, "Publish points failed", it) }
    }

    /** Username dan poin gelar pengirim chat, disimpan selama app hidup supaya tiap gelembung tidak membaca ulang. */
    val infos = MutableStateFlow<Map<String, Pair<String?, Int?>>>(emptyMap())
    private val infoLoading = HashSet<String>()

    fun requestInfo(fid: String) {
        if (me.value == null || !isCode(fid) || fid in infos.value || !infoLoading.add(fid)) return
        db().collection("directory").document(fid).get()
            .addOnSuccessListener {
                infoLoading.remove(fid)
                val username = shownUsername(fid, it.getString("username"))
                val points = it.getLong("points")?.toInt()
                loadProfile(fid) { p -> infos.value = infos.value + (fid to (username to (p?.points ?: points))) }
            }
            .addOnFailureListener { infoLoading.remove(fid) }
    }

    fun publicInfo(fid: String, done: (String?, Int?) -> Unit) {
        db().collection("directory").document(fid).get()
            .addOnSuccessListener {
                val username = shownUsername(fid, it.getString("username"))
                val points = it.getLong("points")?.toInt()
                loadProfile(fid) { p -> done(username, p?.points ?: points) }
            }
            .addOnFailureListener { done(null, null) }
    }

    /** Username milik sendiri (publik maupun privat). */
    fun ownUsername(done: (String?) -> Unit) {
        val uid = AurelyFirebase.auth.currentUser?.uid ?: return done(null)
        db().collection("handles").document(fidOf(uid)).get()
            .addOnSuccessListener { done(shownUsername(fidOf(uid), it.getString("username"))) }
            .addOnFailureListener { done(null) }
    }


    /** Username untuk ditampilkan: bawaan "user<ID>" (atau kosong) disembunyikan karena cuma mengulang ID. */
    fun shownUsername(fid: String, raw: String?): String? = raw?.takeUnless { it.isBlank() || it == "user$fid" }

    /** Dari nama akun (bukan email); kalau sudah dipakai, ditambah potongan ID. */
    private fun usernameChoices(fid: String): List<String> {
        val base =
            AurelyFirebase.auth.currentUser?.displayName.orEmpty().lowercase()
                .filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }.take(14)
        val named = if (base.length >= 3) listOf(base, base + "." + fid.take(4)) else emptyList()
        return (named + "user$fid").filter(::isUsername)
    }

    private fun claimUsername(choices: List<String>) {
        val next = choices.firstOrNull() ?: return
        saveProfile(next) { ok -> if (!ok) claimUsername(choices.drop(1)) }
    }

    private fun personOf(d: DocumentSnapshot) =
        Person(
            fid = d.id,
            username = shownUsername(d.id, d.getString("username")).orEmpty(),
            name = d.getString("name").orEmpty(),
            photo = d.getString("photo")?.takeIf { it.startsWith("https://") },
        )

    /** Cari satu akun lewat ID yang persis sama. Tidak ada pencarian nama/username dan tidak ada daftar publik. */
    fun search(raw: String, done: (List<Person>) -> Unit) {
        val mine = me.value ?: return done(emptyList())
        val q = raw.trim().lowercase()
        if (!isCode(q) || q == mine) return done(emptyList())
        db().collection("directory").document(q).get()
            .addOnSuccessListener {
                if (it.exists()) {
                    done(listOf(personOf(it)))
                } else {
                    loadProfile(q) { p -> done(listOf(Person(q, "", p?.name.orEmpty(), p?.photo))) }
                }
            }
            .addOnFailureListener { e ->
                report(e)
                done(emptyList())
            }
    }

    /** Minta server mengirim notifikasi ke [fid] (isinya diambil server dari Firestore). Gagal = diam. */
    private fun ping(fid: String) = callServer("notify", JSONObject().put("to", fid))

    /** Minta server mencabut notifikasi pesan yang sudah dihapus di HP [fid]. Gagal = diam. */
    private fun retract(fid: String, message: DirectMessage) =
        callServer("retract", JSONObject().put("to", fid).put("mid", message.id).put("invite", message.kind == "invite"))

    private fun callServer(action: String, payload: JSONObject) {
        val base = BuildConfig.TOGETHER_API_URL.trimEnd('/')
        if (base.isEmpty()) return
        AurelyFirebase.auth.currentUser?.getIdToken(false)?.addOnSuccessListener { result ->
            val token = result.token ?: return@addOnSuccessListener
            val request =
                Request.Builder()
                    .url("$base/v1/together/friends/$action")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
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
