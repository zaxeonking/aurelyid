package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.track.Track
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

fun streakDay(nowMs: Long = System.currentTimeMillis()): Long = (nowMs + 25_200_000L) / 86_400_000L

fun shownStreak(count: Long, day: Long): Long = if (count >= 3 && day >= streakDay() - 1) count else 0

/** Nomor bulan menurut WIB: tahun * 12 + bulan (1-12). */
fun restoreMonth(): Long {
    val now = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT+07:00"))
    return now.get(java.util.Calendar.YEAR) * 12L + now.get(java.util.Calendar.MONTH) + 1
}

/** Jatah yang sudah dipakai bulan ini. */
fun restoreUsed(month: Long?, used: Long?): Long = if (month == restoreMonth()) used ?: 0L else 0L

/** Jatah pulihkan per bulan; harus sama dengan `restoreOk` di firestore.rules. */
fun restoreQuota(count: Long): Long = if (count >= 100) 5 else if (count >= 30) 3 else 1

/** Sisa jatah kalau streak bisa dipulihkan sekarang (tepat satu hari terlewat), selain itu 0. */
fun restoreLeft(count: Long, day: Long, used: Long): Long =
    if (count >= 3 && day == streakDay() - 2) (restoreQuota(count) - used).coerceAtLeast(0) else 0

fun restoreStreak(ref: DocumentReference) {
    AurelyFirebase.firestore.runTransaction { tx ->
        val d = tx.get(ref)
        val count = d.getLong("streak") ?: 0L
        val used = restoreUsed(d.getLong("restoreMonth"), d.getLong("restoreUsed"))
        val total = d.getLong("restores") ?: 0L
        val today = streakDay()
        if (restoreLeft(count, d.getLong("streakDay") ?: 0L, used) > 0) {
            val act = (d.get("act") as? Map<*, *>).orEmpty()
            val done = (d.get("members") as? List<*>).orEmpty().all { act[it] == today }
            tx.update(ref, mapOf("streak" to if (done) count + 1 else count, "streakDay" to if (done) today else today - 1, "restores" to total + 1, "restoreMonth" to restoreMonth(), "restoreUsed" to used + 1))
        }
        null
    }.addOnFailureListener { Log.w("Streak", "Restore failed", it) }
}

data class CollabList(
    val id: String,
    val owner: String,
    val name: String,
    val members: List<String>,
    val names: Map<String, String>,
    val photos: Map<String, String>,
    val keys: List<String>,
    val streak: Long,
    val streakDay: Long,
    val restores: Long = 0L,
    val restoreUsed: Long = 0L,
)

data class CollabTrack(val key: String, val by: String, val data: String, val atMs: Long, val track: Track)

data class CollabPlay(val id: String, val by: String, val title: String, val atMs: Long)

object Collabs {
    private const val TAG = "MvCollab"
    const val LINK_BASE = "https://aurely.my.id/c/"
    const val MAX_MEMBERS = Int.MAX_VALUE
    private val ID_RE = Regex("^[A-Za-z0-9]{20}$")

    val lists = MutableStateFlow<List<CollabList>>(emptyList())
    val open = MutableStateFlow<CollabList?>(null)
    val tracks = MutableStateFlow<List<CollabTrack>>(emptyList())
    val plays = MutableStateFlow<List<CollabPlay>>(emptyList())
    val pending = MutableStateFlow<String?>(null)

    private var app: AurelyApp? = null
    private var listsReg: ListenerRegistration? = null
    private var openReg: ListenerRegistration? = null
    private var tracksReg: ListenerRegistration? = null
    private var playsReg: ListenerRegistration? = null
    private var friendsReg: ListenerRegistration? = null
    private var reconciling = false

    // Hanya berisi data yang sudah dipastikan server; null = belum boleh dipakai untuk menghapus apa pun.
    private val serverLists = MutableStateFlow<List<CollabList>?>(null)
    private val serverFriends = MutableStateFlow<Set<String>?>(null)
    private var listening = false
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }

    private fun col() = AurelyFirebase.firestore.collection("collabs")
    private fun prefs() = app?.getSharedPreferences("mv_friends", Context.MODE_PRIVATE)
    private fun fail(e: Exception) {
        Log.w(TAG, "Collab operation failed", e)
        Friends.failed.value = true
    }

    private val expiredState = MutableStateFlow<String?>(null)
    val expired: kotlinx.coroutines.flow.StateFlow<String?> get() = expiredState

    /** Hasilnya "id" atau "id?k=kode" (kode ada sesudah link pernah direset). */
    fun parseLink(raw: String): String? {
        val code = raw.substringBefore('#').substringAfter("?k=", "").substringBefore('&').takeIf { ID_RE.matches(it) }
        val text = raw.substringBefore('?').substringBefore('#').trimEnd('/')
        val id =
            when {
                text.startsWith(LINK_BASE) -> text.removePrefix(LINK_BASE)
                text.startsWith("aurely://c/") -> text.removePrefix("aurely://c/")
                else -> return null
            }
        if (!ID_RE.matches(id)) return null
        return if (code == null) id else "$id?k=$code"
    }

    private fun secret(id: String) = col().document(id).collection("secret").document("link")

    /** Isi link/undangan yang berlaku sekarang. */
    fun refFor(id: String, onRef: (String) -> Unit) {
        secret(id).get()
            .addOnSuccessListener { d ->
                val code = d.getString("code").orEmpty()
                onRef(if (code.isEmpty()) id else "$id?k=$code")
            }
            .addOnFailureListener(::fail)
    }

    /** Hanya pemilik. Link dan undangan lama tidak bisa dipakai gabung lagi. */
    fun resetLink(id: String, onDone: () -> Unit) {
        secret(id).set(mapOf("code" to col().document().id))
            .addOnSuccessListener { onDone() }
            .addOnFailureListener(::fail)
    }

    fun onAccount(app: AurelyApp, fid: String?) {
        this.app = app
        listsReg?.remove()
        friendsReg?.remove()
        serverLists.value = null
        serverFriends.value = null
        close()
        lists.value = emptyList()
        setPending(pending.value ?: prefs()?.getString("pending_collab", null))
        if (fid == null) return
        listsReg =
            col().whereArrayContains("members", fid).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) {
                    serverLists.value = null
                    return@addSnapshotListener fail(error)
                }
                lists.value = snap?.documents?.mapNotNull(::parse).orEmpty().sortedBy { it.name.lowercase() }
                serverLists.value = lists.value.takeIf { snap?.metadata?.isFromCache == false && !snap.metadata.hasPendingWrites() }
            }
        friendsReg =
            AurelyFirebase.firestore.collection("friends").whereArrayContains("members", fid)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                    if (error != null || snap == null || snap.metadata.isFromCache) {
                        serverFriends.value = null
                        return@addSnapshotListener
                    }
                    serverFriends.value =
                        snap.documents
                            .filter { it.getString("status") == "accepted" && it.getBoolean("unfriended") != true }
                            .flatMap { (it.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty() }
                            .filter { it != fid }
                            .toSet()
                }
        watchFriendship()
        watchPlayback()
        Mirror.start(app)
    }

    fun invited(ref: String) {
        val id = ref.substringBefore("?k=")
        if (!ID_RE.matches(id)) return
        val code = ref.substringAfter("?k=", "")
        prefs()?.edit()?.putString("collab_code_$id", code)?.apply()
        expiredState.value = null
        setPending(id)
        Friends.screen.value = "collab:$id"
    }

    fun setPending(id: String?) {
        pending.value = id
        prefs()?.edit()?.putString("pending_collab", id)?.apply()
    }

    @Suppress("UNCHECKED_CAST")
    private fun parse(d: DocumentSnapshot): CollabList? {
        if (!d.exists()) return null
        return CollabList(
            id = d.id,
            owner = d.getString("owner") ?: return null,
            name = d.getString("name").orEmpty(),
            members = (d.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            names = d.get("names") as? Map<String, String> ?: emptyMap(),
            photos = d.get("photos") as? Map<String, String> ?: emptyMap(),
            keys = (d.get("keys") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            streak = d.getLong("streak") ?: 0L,
            streakDay = d.getLong("streakDay") ?: 0L,
            restores = d.getLong("restores") ?: 0L,
            restoreUsed = restoreUsed(d.getLong("restoreMonth"), d.getLong("restoreUsed")),
        )
    }

    fun create(name: String, openAfter: Boolean = true, onId: (String) -> Unit = {}, onSaved: () -> Unit = {}) {
        val mine = Friends.me.value ?: return
        val clean = name.trim().take(60).ifEmpty { return }
        val ref = col().document()
        onId(ref.id)
        ref.set(
            mapOf(
                "owner" to mine,
                "name" to clean,
                "members" to listOf(mine),
                "names" to mapOf(mine to Friends.myName()),
                "photos" to mapOf(mine to Friends.myPhoto()),
                "keys" to emptyList<String>(),
                "act" to emptyMap<String, Long>(),
                "streak" to 0L,
                "streakDay" to 0L,
            ),
        ).addOnSuccessListener { onSaved() }.addOnFailureListener(::fail)
        if (openAfter) Friends.screen.value = "collab:${ref.id}"
    }

    fun show(id: String) {
        close()
        openReg =
            col().document(id).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) return@addSnapshotListener fail(error)
                val list = snap?.let(::parse)
                open.value = list
                val mine = Friends.me.value
                if (list != null && mine !in list.members && tracksReg != null) {
                    // Dikeluarkan saat halaman terbuka: berhenti membaca isi playlist.
                    tracksReg?.remove()
                    playsReg?.remove()
                    tracksReg = null
                    playsReg = null
                    tracks.value = emptyList()
                    plays.value = emptyList()
                }
                if (list != null && mine in list.members && tracksReg == null && snap?.metadata?.hasPendingWrites() == false) {
                    if (pending.value == id) setPending(null)
                    listenInside(id)
                }
            }
    }

    private fun listenInside(id: String) {
        tracksReg =
            col().document(id).collection("tracks").addSnapshotListener { snap, error ->
                if (error != null) return@addSnapshotListener fail(error)
                tracks.value =
                    snap?.documents.orEmpty().mapNotNull { d ->
                        val data = d.getString("data") ?: return@mapNotNull null
                        val track = Friends.decodeTrack(data) ?: return@mapNotNull null
                        val at = d.getTimestamp("at", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                        CollabTrack(d.id, d.getString("by").orEmpty(), data, at, track)
                    }.sortedBy { it.atMs }
            }
        playsReg =
            col().document(id).collection("plays").orderBy("at", Query.Direction.DESCENDING).limit(50)
                .addSnapshotListener { snap, error ->
                    if (error != null) return@addSnapshotListener fail(error)
                    plays.value =
                        snap?.documents.orEmpty().map { d ->
                            val at = d.getTimestamp("at", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                            CollabPlay(d.id, d.getString("by").orEmpty(), d.getString("title").orEmpty(), at)
                        }
                }
    }

    fun close() {
        openReg?.remove()
        tracksReg?.remove()
        playsReg?.remove()
        openReg = null
        tracksReg = null
        playsReg = null
        open.value = null
        tracks.value = emptyList()
        plays.value = emptyList()
    }

    fun join(list: CollabList) {
        val mine = Friends.me.value ?: return
        val code = prefs()?.getString("collab_code_${list.id}", "").orEmpty()
        val update = hashMapOf<String, Any>(
            "members" to FieldValue.arrayUnion(mine),
            "names.$mine" to Friends.myName(),
            "photos.$mine" to Friends.myPhoto(),
        )
        if (code.isNotEmpty()) update["joins.$mine"] = code
        col().document(list.id).update(update).addOnSuccessListener {
            setPending(null)
            show(list.id)
        }.addOnFailureListener { e ->
            val denied = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
                com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
            if (denied) expiredState.value = list.id else fail(e)
        }
    }

    fun keyOf(track: Track): String =
        MessageDigest.getInstance("SHA-256").digest(Mirror.key(track).toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(20)

    fun addCurrent(list: CollabList): Boolean {
        val mine = Friends.me.value ?: return false
        val track = app?.playbackHost?.snapshot?.value?.state?.currentTrack ?: return false
        val data = Friends.encodeTrack(track) ?: return false
        val key = keyOf(track)
        if (key in list.keys || list.keys.size >= 200) return true
        val batch = AurelyFirebase.firestore.batch()
        batch.set(
            col().document(list.id).collection("tracks").document(key),
            mapOf("by" to mine, "data" to data, "at" to FieldValue.serverTimestamp()),
        )
        batch.update(col().document(list.id), "keys", FieldValue.arrayUnion(key))
        batch.commit().addOnFailureListener(::fail)
        return true
    }

    fun removeTrack(list: CollabList, key: String) {
        val batch = AurelyFirebase.firestore.batch()
        batch.delete(col().document(list.id).collection("tracks").document(key))
        batch.update(col().document(list.id), "keys", FieldValue.arrayRemove(key))
        batch.commit().addOnFailureListener(::fail)
    }

    fun playFrom(index: Int) {
        val queue = tracks.value.map { it.track }
        if (index in queue.indices) app?.playbackHost?.dispatch(UserAction.PlayQueue(queue, index))
    }

    fun leave(list: CollabList) {
        val mine = Friends.me.value ?: return
        val doc = col().document(list.id)
        if (list.owner == mine) {
            val batch = AurelyFirebase.firestore.batch()
            tracks.value.forEach { batch.delete(doc.collection("tracks").document(it.key)) }
            plays.value.forEach { batch.delete(doc.collection("plays").document(it.id)) }
            batch.delete(doc.collection("secret").document("link"))
            batch.delete(doc)
            close()
            batch.commit().addOnFailureListener(::fail)
        } else {
            close()
            quit(list.id, mine)
        }
    }

    private fun quit(id: String, mine: String) {
        col().document(id).update(
            mapOf(
                "members" to FieldValue.arrayRemove(mine),
                "names.$mine" to FieldValue.delete(),
                "photos.$mine" to FieldValue.delete(),
                "act.$mine" to FieldValue.delete(),
            ),
        ).addOnFailureListener(::fail)
    }

    /** Hanya pemilik: keluarkan satu anggota. Lagu yang sudah dia tambahkan tetap ada. */
    fun kick(list: CollabList, fid: String) {
        if (list.owner != Friends.me.value || fid == list.owner) return
        col().document(list.id).update(
            mapOf(
                "members" to FieldValue.arrayRemove(fid),
                "names.$fid" to FieldValue.delete(),
                "photos.$fid" to FieldValue.delete(),
                "act.$fid" to FieldValue.delete(),
            ),
        ).addOnFailureListener(::fail)
    }

    private fun watchFriendship() {
        if (reconciling) return
        reconciling = true
        scope.launch {
            combine(serverLists, serverFriends) { l, f -> l to f }.collectLatest { (all, friends) ->
                if (all == null || friends == null) return@collectLatest
                // Jeda: dua listener bisa tiba tidak bersamaan.
                delay(5_000L)
                val mine = Friends.me.value ?: return@collectLatest
                all.forEach { list ->
                    runCatching { reconcile(mine, list, friends) }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        Log.w(TAG, "Unfriend cleanup failed", it)
                    }
                }
            }
        }
    }

    private suspend fun reconcile(mine: String, list: CollabList, friends: Set<String>) {
        if (list.owner != mine) {
            // Sudah tidak berteman dengan pemilik: keluar sendiri.
            if (list.owner !in friends) {
                if (open.value?.id == list.id) closeScreen(list.id)
                quit(list.id, mine)
            }
            return
        }
        val prefs = prefs() ?: return
        val seenKey = "collab_seen_${list.id}"
        val current = list.members.filter { it != mine }.toSet()
        val strangers = current - friends
        // Anggota yang tadinya ada lalu keluar sendiri karena dia yang meng-unfriend.
        val goneStrangers = prefs.getStringSet(seenKey, emptySet()).orEmpty() - current - friends
        if ((strangers.isNotEmpty() || goneStrangers.isNotEmpty()) && (current - strangers).isEmpty()) {
            dissolve(mine, list)
            prefs.edit().remove(seenKey).apply()
        } else {
            strangers.forEach { kick(list, it) }
            prefs.edit().putStringSet(seenKey, current - strangers).apply()
        }
    }

    private fun closeScreen(id: String) {
        close()
        if (Friends.screen.value == "collab:$id") Friends.screen.value = ""
    }

    /** Tinggal pemilik sendiri: kembali jadi playlist biasa di HP, data bareng di server dihapus. */
    private suspend fun dissolve(mine: String, list: CollabList) {
        val app = app ?: return
        if (!Mirror.detach(app, mine, list)) return
        val doc = col().document(list.id)
        val inside =
            doc.collection("tracks").get(Source.SERVER).await().documents +
                doc.collection("plays").get(Source.SERVER).await().documents
        inside.chunked(400).forEach { part ->
            val batch = AurelyFirebase.firestore.batch()
            part.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
        closeScreen(list.id)
        val batch = AurelyFirebase.firestore.batch()
        batch.delete(doc.collection("secret").document("link"))
        batch.delete(doc)
        batch.commit().await()
    }

    private fun watchPlayback() {
        if (listening) return
        val host = app?.playbackHost ?: return
        listening = true
        scope.launch {
            host.snapshot
                .map { s -> s.state.currentTrack?.takeIf { s.state.status == PlaybackStatus.Playing } }
                .distinctUntilChanged { a, b -> a?.id == b?.id }
                .collectLatest { track ->
                    if (track == null) return@collectLatest
                    delay(30_000L)
                    val mine = Friends.me.value ?: return@collectLatest
                    val key = keyOf(track)
                    lists.value.filter { key in it.keys }.forEach { record(it.id, mine, track.title) }
                }
        }
    }

    fun restore(id: String) = restoreStreak(col().document(id))

    private fun record(id: String, mine: String, title: String) {
        val doc = col().document(id)
        doc.collection("plays").add(mapOf("by" to mine, "title" to title.take(200), "at" to FieldValue.serverTimestamp()))
            .addOnFailureListener { Log.w(TAG, "History failed", it) }
        AurelyFirebase.firestore.runTransaction { tx ->
            val d = tx.get(doc)
            val members = (d.get("members") as? List<*>).orEmpty()
            val act = (d.get("act") as? Map<*, *>).orEmpty()
            val today = streakDay()
            if (act[mine] != today) {
                val update = hashMapOf<String, Any>("act.$mine" to today)
                val last = d.getLong("streakDay") ?: 0L
                if (restoreLeft(d.getLong("streak") ?: 0L, last, restoreUsed(d.getLong("restoreMonth"), d.getLong("restoreUsed"))) == 0L && members.size >= 2 && last != today && members.all { it == mine || act[it] == today }) {
                    update["streak"] = if (last == today - 1) (d.getLong("streak") ?: 0L) + 1 else 1L
                    update["streakDay"] = today
                }
                tx.update(doc, update)
            }
            null
        }.addOnFailureListener { Log.w(TAG, "Streak failed", it) }
    }
}
