package id.my.aurely.app.friends

import androidx.compose.runtime.mutableStateMapOf
import id.my.aurely.app.together.PublicTogetherRoom
import java.util.Date
import com.google.firebase.Timestamp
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

data class FriendLink(
    val pair: String,
    val fid: String,
    val name: String,
    val photo: String?,
    val accepted: Boolean,
    val incoming: Boolean,
    val lastText: String,
    val lastFromMe: Boolean,
    val lastAtMs: Long,
    val deliveredAtMs: Long = 0L,
    val readAtMs: Long = 0L,
    val myDeliveredAtMs: Long = 0L,
    val myReadAtMs: Long = 0L,
    val playing: String = "",
    val playingAtMs: Long = 0L,
    val sharingMine: Boolean = false,
    val streak: Long = 0L,
    val streakDay: Long = 0L,
    val typingAtMs: Long = 0L,
    val restores: Long = 0L,
    val restoreUsed: Long = 0L,
    val blockedBy: List<String> = emptyList(),
    val createdAtMs: Long = 0L,
    /** Sudah di-unfriend, pesannya sedang dihapus. */
    val ending: Boolean = false,
) {
    /** Salah satu pihak memblokir: riwayat tetap bisa dibaca, chat dikunci. */
    val chatOff: Boolean get() = blockedBy.isNotEmpty()
    val unread: Boolean get() = accepted && !lastFromMe && lastAtMs > myReadAtMs
}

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
    val card: String = "",
) {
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

data class ReplyTo(val mid: String, val from: String, val text: String)

object Friends {
    private const val TAG = "MvFriends"
    const val ROUTE_PREFIX = "aurely://friends/"

    val me = MutableStateFlow<String?>(null)
    val links = MutableStateFlow<List<FriendLink>>(emptyList())
    val blocked = MutableStateFlow<Map<String, String>>(emptyMap())
    val messages = MutableStateFlow<List<DirectMessage>>(emptyList())

    val failed = MutableStateFlow(false)

    val screen = MutableStateFlow<String?>(null)

    private var started = false
    private var app: AurelyApp? = null
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    private const val PREFS = "mv_friends"
    private const val KEY_SHARE = "share_listening"
    private const val MAX_SHARE_FRIENDS = Int.MAX_VALUE

    val shareListening = MutableStateFlow(true)

    val joinRequest = MutableStateFlow<String?>(null)

    /** Ketikan yang belum dikirim per chat. Hanya di memori: hilang kalau app ditutup. */
    val drafts = mutableStateMapOf<String, Pair<String, DirectMessage?>>()
    private var profileReg: ListenerRegistration? = null
    private val http by lazy { OkHttpClient() }

    val profile = MutableStateFlow<MyProfile?>(null)
    private var linksReg: ListenerRegistration? = null
    private var blocksReg: ListenerRegistration? = null
    private var chatReg: ListenerRegistration? = null
    private var chatFid: String? = null

    fun fidOf(uid: String): String =
        MessageDigest.getInstance("SHA-256").digest("pchat:$uid".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(12)

    const val LINK_BASE = "https://aurely.my.id/f/"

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
        app?.let { a ->
            scope.launch {
                syncPublicAvatar(a) { url ->
                    customPhoto.value = url
                    me.value?.let { fid -> db().collection("directory").document(fid).update("photo", myPhoto()) }
                }
            }
        }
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
        val friends = links.map { list -> list.filter { it.accepted && !it.chatOff }.take(MAX_SHARE_FRIENDS).map { it.pair } }.distinctUntilChanged()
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
        drafts.clear()
        links.value = emptyList()
        blocked.value = emptyMap()
        if (me.value != null) screen.value = null
        me.value = fid
        app?.let { Collabs.onAccount(it, fid) }
        Presence.onAccount(fid)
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
                    val all = snap?.documents?.mapNotNull { parse(it, fid) }.orEmpty()
                    // Penghapusan yang terputus (app ditutup, offline) dilanjutkan di sini.
                    if (snap?.metadata?.hasPendingWrites() == false) all.filter { it.ending }.forEach { purge(it.pair) }
                    val list = all.filter { !it.ending }.sortedByDescending { it.lastAtMs }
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
            restores = d.getLong("restores") ?: 0L,
            restoreUsed = restoreUsed(d.getLong("restoreMonth"), d.getLong("restoreUsed")),
            blockedBy = (d.get("blockedBy") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            createdAtMs = timeOf(d, "createdAt"),
            ending = d.getBoolean("unfriended") == true,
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

    fun markDelivered(fid: String) {
        if (!isCode(fid)) return
        runCatching {
            val mine = AurelyFirebase.auth.currentUser?.uid?.let(::fidOf) ?: return
            val task = doc(pairOf(mine, fid)).update("delivered.$mine", FieldValue.serverTimestamp())
            Tasks.await(task, 5, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "Delivered mark failed", it) }
    }

    fun senderInfo(fid: String): Pair<String?, String?> =
        runCatching {
            val d = Tasks.await(AurelyFirebase.firestore.collection("directory").document(fid).get(), 4, TimeUnit.SECONDS)
            d.getString("name")?.takeIf { it.isNotBlank() } to d.getString("photo")?.takeIf { it.startsWith("https://") }
        }.getOrDefault(null to null)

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

    fun replyFromNotification(fid: String, text: String): Boolean {
        val body = text.trim()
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
                ),
            )
            Tasks.await(batch.commit(), 7, TimeUnit.SECONDS)
            // Terpisah: rules menolak lastText dan read/delivered dalam satu tulisan.
            doc(pair)
                .update(mapOf("read.$mine" to FieldValue.serverTimestamp(), "delivered.$mine" to FieldValue.serverTimestamp()))
                .addOnFailureListener { Log.w(TAG, "Read mark failed", it) }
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

    fun myPhoto(): String {
        val user = AurelyFirebase.auth.currentUser ?: return ""
        val custom = app?.let { publicAvatarUrl(it, user.uid) }
        return (custom ?: user.photoUrl?.toString())?.takeIf { it.startsWith("https://") && it.length <= 500 }.orEmpty()
    }

    val customPhoto = MutableStateFlow<String?>(null)

    val photos = MutableStateFlow<Map<String, String>>(emptyMap())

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

    fun remove(link: FriendLink) {
        failed.value = false
        if (!link.accepted) {
            doc(link.pair).delete().addOnFailureListener(::report)
            return
        }
        // Unfriend: tandai dulu (rules baru mengizinkan hapus pesan dua pihak), lalu hapus semuanya.
        links.value = links.value.filter { it.pair != link.pair }
        drafts.remove(link.pair)
        doc(link.pair).update("unfriended", true)
            .addOnSuccessListener { purge(link.pair) }
            .addOnFailureListener(::report)
    }

    private val purging = HashSet<String>()

    /** Hapus pesan per 400 sampai habis, baru dokumen pertemanannya. */
    private fun purge(pair: String) {
        if (!purging.add(pair)) return
        fun stop(e: Exception) {
            purging.remove(pair)
            Log.w(TAG, "Purge failed", e)
        }
        fun next() {
            doc(pair).collection("messages").limit(400).get(Source.SERVER)
                .addOnSuccessListener { snap ->
                    if (snap.isEmpty) {
                        doc(pair).delete().addOnSuccessListener { purging.remove(pair) }.addOnFailureListener(::stop)
                    } else {
                        val batch = AurelyFirebase.firestore.batch()
                        snap.documents.forEach { batch.delete(it.reference) }
                        batch.commit().addOnSuccessListener { next() }.addOnFailureListener(::stop)
                    }
                }.addOnFailureListener(::stop)
        }
        next()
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
        links.value.firstOrNull { it.fid == fid }?.let {
            if (it.accepted) {
                // Satu update: playing dan typing ikut dibersihkan (rules blockedBy mengizinkannya).
                batch.update(
                    doc(it.pair),
                    mapOf(
                        "blockedBy" to FieldValue.arrayUnion(mine),
                        "playing.$mine" to FieldValue.delete(),
                        "typing.$mine" to FieldValue.delete(),
                    ),
                )
            } else {
                batch.delete(doc(it.pair))
            }
        }
        batch.commit().addOnFailureListener(::report)
    }

    fun unblock(fid: String) {
        val mine = me.value ?: return
        val batch = AurelyFirebase.firestore.batch()
        batch.delete(blockDoc(mine, fid))
        links.value.firstOrNull { it.fid == fid && mine in it.blockedBy }?.let {
            batch.update(doc(it.pair), "blockedBy", FieldValue.arrayRemove(mine))
        }
        batch.commit().addOnFailureListener(::report)
    }

    fun openChat(link: FriendLink) {
        val mine = me.value ?: return
        closeChat()
        chatFid = link.fid
        chatLimit = CHAT_PAGE
        listenChat(link, mine)
    }

    /** Dipanggil saat gulir mendekati pesan tertua: muat satu halaman lagi. */
    fun loadOlder(link: FriendLink) {
        val mine = me.value ?: return
        if (chatFid != link.fid || messages.value.size < chatLimit) return
        chatLimit += CHAT_PAGE
        chatReg?.remove()
        listenChat(link, mine)
    }

    private const val CHAT_PAGE = 100L
    private var chatLimit = CHAT_PAGE

    private fun listenChat(link: FriendLink, mine: String) {
        chatReg =
            doc(link.pair).collection("messages")
                .whereGreaterThan("at", Timestamp(Date(link.createdAtMs)))
                .orderBy("at", Query.Direction.DESCENDING).limit(chatLimit)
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
                                card = it.getString("card").orEmpty(),
                            )
                        }.reversed()
                }
    }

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

    val hidden = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    fun loadHidden(pair: String) {
        hidden.value = hidden.value + (pair to prefs()?.getStringSet("hidden_$pair", emptySet())?.toSet().orEmpty())
    }

    fun lastHidden(link: FriendLink): Boolean = link.lastAtMs > 0 && prefs()?.getLong("hidden_last_${link.pair}", 0L) == link.lastAtMs

    fun deleteForMe(link: FriendLink, message: DirectMessage) {
        val next = hidden.value[link.pair].orEmpty() + message.id
        hidden.value = hidden.value + (link.pair to next)
        val edit = prefs()?.edit()?.putStringSet("hidden_${link.pair}", next)
        if (messages.value.lastOrNull()?.id == message.id) edit?.putLong("hidden_last_${link.pair}", link.lastAtMs)
        edit?.apply()
    }

    const val DELETE_ALL_WINDOW_MS = Long.MAX_VALUE / 4

    private val quoteRef = Regex("""^\{"mid":"[A-Za-z0-9]{1,40}","from":"[0-9a-f]{12}","text":.*\}$""", RegexOption.DOT_MATCHES_ALL)

    fun deleteForAll(link: FriendLink, message: DirectMessage, placeholder: String) {
        if (!message.mine || System.currentTimeMillis() - message.atMs >= DELETE_ALL_WINDOW_MS) return
        failed.value = false
        val chat = doc(link.pair)
        val batch = AurelyFirebase.firestore.batch()
        batch.delete(chat.collection("messages").document(message.id))
        messages.value
            .filter { it.id != message.id && it.reply?.mid == message.id && quoteRef.matches(it.ref) }
            .take(15)
            .forEach {
                batch.update(chat.collection("messages").document(it.id), "ref", it.ref.substringBefore(",\"text\":") + ",\"text\":\"\"}")
            }
        if (messages.value.lastOrNull()?.id == message.id) {
            batch.update(chat, mapOf("lastText" to placeholder, "lastKind" to "", "lastRef" to ""))
        }
        batch.commit()
            .addOnSuccessListener { retract(link.fid, message) }
            .addOnFailureListener(::report)
    }

    fun send(link: FriendLink, text: String, replyTo: DirectMessage? = null): Boolean {
        if (link.chatOff) return false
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

    fun sendTrack(link: FriendLink, track: Track): Boolean {
        val ref = encodeTrack(track) ?: return false
        return post(link, "${track.title} - ${track.artistText}", "song", ref)
    }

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

    fun sendCollab(link: FriendLink, collabId: String, name: String) {
        post(link, "Ngajak bikin playlist bareng: $name", "collab", collabId)
    }

    fun restore(link: FriendLink) = restoreStreak(doc(link.pair))

    private fun bumpStreak(link: FriendLink, mine: String) {
        val ref = doc(link.pair)
        AurelyFirebase.firestore.runTransaction { tx ->
            val d = tx.get(ref)
            val today = streakDay()
            if (d.getLong("act.$mine") != today) {
                val update = hashMapOf<String, Any>("act.$mine" to today)
                val last = d.getLong("streakDay") ?: 0L
                if (restoreLeft(d.getLong("streak") ?: 0L, last, restoreUsed(d.getLong("restoreMonth"), d.getLong("restoreUsed"))) == 0L && last != today && d.getLong("act.${link.fid}") == today) {
                    update["streak"] = if (last == today - 1) (d.getLong("streak") ?: 0L) + 1 else 1L
                    update["streakDay"] = today
                }
                tx.update(ref, update)
            }
            null
        }.addOnFailureListener { Log.w(TAG, "Streak failed", it) }
    }

    /** Potret lagu yang sedang diputar, untuk kartu undangan. */
    private fun roomCard(): String {
        val track = app?.playbackHost?.snapshot?.value?.state?.currentTrack ?: return ""
        return JSONObject()
            .put("title", track.title.take(80))
            .put("artist", track.artistText.take(80))
            .put("cover", track.coverUrl?.takeIf { it.startsWith("https://") && it.length <= 600 }.orEmpty())
            .put("host", myName().take(24))
            .toString()
            .takeIf { it.length <= 1000 }
            .orEmpty()
    }

    fun decodeRoomCard(code: String, card: String): PublicTogetherRoom? =
        runCatching {
            val o = JSONObject(card)
            val title = o.getString("title")
            PublicTogetherRoom(
                code = code,
                title = title,
                host = o.optString("host"),
                listeners = 0,
                coverUrl = o.optString("cover").takeIf { it.startsWith("https://") },
                nowPlaying = listOf(title, o.optString("artist")).filter { it.isNotBlank() }.joinToString(" \u00B7 "),
            )
        }.getOrNull()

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
                post(link, "Ngajak Dengar Bareng", "invite", code, roomCard())
            }
        }
    }

    private fun post(link: FriendLink, text: String, kind: String, ref: String, card: String = ""): Boolean {
        val mine = me.value ?: return false
        val body = text.trim()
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
                if (card.isNotEmpty()) put("card", card)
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

    private fun db() = AurelyFirebase.firestore

    fun cleanUsername(raw: String): String = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC).lowercase()

    private fun isUsernameChar(c: Char) =
        c.isLetterOrDigit() || c == '.' || c == '_' || c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK

    fun isUsername(raw: String): Boolean {
        val scripts = raw.map { Character.UnicodeScript.of(it.code) }.toSet()
        val lookalike = Character.UnicodeScript.LATIN in scripts &&
            (Character.UnicodeScript.CYRILLIC in scripts || Character.UnicodeScript.GREEK in scripts)
        return raw.length in 3..20 && raw == cleanUsername(raw) && raw.all(::isUsernameChar) && !lookalike && !isCode(raw)
    }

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

    fun publicUsername(fid: String, done: (String?) -> Unit) {
        db().collection("directory").document(fid).get()
            .addOnSuccessListener { done(shownUsername(fid, it.getString("username"))) }
            .addOnFailureListener { done(null) }
    }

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

    fun isMuted(context: Context, fid: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_MUTED, emptySet())?.contains(fid) == true

    val cleared = MutableStateFlow<Map<String, Long>>(emptyMap())

    fun loadCleared(pair: String) {
        val at = prefs()?.getLong("clear_$pair", 0L) ?: 0L
        if (at > 0L) cleared.value = cleared.value + (pair to at)
    }

    fun clearChat(link: FriendLink) {
        val at = maxOf(link.lastAtMs, messages.value.takeIf { chatFid == link.fid }?.maxOfOrNull { it.atMs } ?: 0L)
        prefs()?.edit()?.putLong("clear_${link.pair}", at)?.apply()
        cleared.value = cleared.value + (link.pair to at)
    }

    fun publishPoints(points: Int) {
        val mine = me.value ?: return
        db().collection("directory").document(mine).update("points", points)
            .addOnFailureListener { Log.w(TAG, "Publish points failed", it) }
    }

    val infos = MutableStateFlow<Map<String, Pair<String?, Int?>>>(emptyMap())
    private val infoLoading = HashSet<String>()

    fun requestInfo(fid: String) {
        if (me.value == null || !isCode(fid) || fid in infos.value || !infoLoading.add(fid)) return
        db().collection("directory").document(fid).get()
            .addOnSuccessListener {
                infoLoading.remove(fid)
                val username = shownUsername(fid, it.getString("username"))
                val points = it.getLong("points")?.toInt()
                loadProfile(fid) { p ->
                    p?.photo?.let { photo -> photos.value = photos.value + (fid to photo) }
                    infos.value = infos.value + (fid to (username to (p?.points ?: points)))
                }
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

    fun ownUsername(done: (String?) -> Unit) {
        val uid = AurelyFirebase.auth.currentUser?.uid ?: return done(null)
        db().collection("handles").document(fidOf(uid)).get()
            .addOnSuccessListener { done(shownUsername(fidOf(uid), it.getString("username"))) }
            .addOnFailureListener { done(null) }
    }

    fun shownUsername(fid: String, raw: String?): String? = raw?.takeUnless { it.isBlank() || it == "user$fid" }

    private fun usernameChoices(fid: String): List<String> {
        val base =
            cleanUsername(AurelyFirebase.auth.currentUser?.displayName.orEmpty())
                .filter(::isUsernameChar).take(14)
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

    private fun ping(fid: String) = callServer("notify", JSONObject().put("to", fid))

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
