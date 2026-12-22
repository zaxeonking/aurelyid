package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Hari dalam WIB; sama dengan hitungan di firestore.rules. */
fun streakDay(nowMs: Long = System.currentTimeMillis()): Long = (nowMs + 25_200_000L) / 86_400_000L

/** Streak baru tampil setelah 3 hari, dan padam bila sehari penuh terlewat. */
fun shownStreak(count: Long, day: Long): Long = if (count >= 3 && day >= streakDay() - 1) count else 0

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
)

data class CollabTrack(val key: String, val by: String, val data: String, val atMs: Long, val track: Track)

data class CollabPlay(val id: String, val by: String, val title: String, val atMs: Long)

/** Playlist kolaborasi: `collabs/{id}` dengan subkoleksi `tracks` dan `plays` (lihat firestore.rules). */
object Collabs {
    private const val TAG = "MvCollab"
    const val LINK_BASE = "https://aurely.my.id/c/"
    const val MAX_MEMBERS = 10
    private val ID_RE = Regex("^[A-Za-z0-9]{20}$")

    val lists = MutableStateFlow<List<CollabList>>(emptyList())
    /** Playlist yang sedang dibuka (bisa belum jadi anggota: undangan). */
    val open = MutableStateFlow<CollabList?>(null)
    val tracks = MutableStateFlow<List<CollabTrack>>(emptyList())
    val plays = MutableStateFlow<List<CollabPlay>>(emptyList())
    /** Undangan dari tautan/chat yang belum diterima. */
    val pending = MutableStateFlow<String?>(null)

    private var app: AurelyApp? = null
    private var listsReg: ListenerRegistration? = null
    private var openReg: ListenerRegistration? = null
    private var tracksReg: ListenerRegistration? = null
    private var playsReg: ListenerRegistration? = null
    private var listening = false
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }

    private fun col() = AurelyFirebase.firestore.collection("collabs")
    private fun prefs() = app?.getSharedPreferences("mv_friends", Context.MODE_PRIVATE)
    private fun fail(e: Exception) {
        Log.w(TAG, "Collab operation failed", e)
        Friends.failed.value = true
    }

    fun parseLink(raw: String): String? {
        val text = raw.substringBefore('?').substringBefore('#').trimEnd('/')
        val id =
            when {
                text.startsWith(LINK_BASE) -> text.removePrefix(LINK_BASE)
                text.startsWith("aurely://c/") -> text.removePrefix("aurely://c/")
                else -> return null
            }
        return id.takeIf { ID_RE.matches(it) }
    }

    /** Dipanggil Friends tiap akun berganti. */
    fun onAccount(app: AurelyApp, fid: String?) {
        this.app = app
        listsReg?.remove()
        close()
        lists.value = emptyList()
        // Undangan dari tautan bisa tiba sebelum app siap: simpan yang sudah ada di memori.
        setPending(pending.value ?: prefs()?.getString("pending_collab", null))
        if (fid == null) return
        listsReg =
            col().whereArrayContains("members", fid).limit(30).addSnapshotListener { snap, error ->
                if (error != null) return@addSnapshotListener fail(error)
                lists.value = snap?.documents?.mapNotNull(::parse).orEmpty().sortedBy { it.name.lowercase() }
            }
        watchPlayback()
        Mirror.start(app)
    }

    fun invited(id: String) {
        if (!ID_RE.matches(id)) return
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
        )
    }

    fun create(name: String, onId: (String) -> Unit = {}, onSaved: () -> Unit = {}) {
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
        Friends.screen.value = "collab:${ref.id}"
    }

    fun show(id: String) {
        close()
        openReg =
            col().document(id).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) return@addSnapshotListener fail(error)
                val list = snap?.let(::parse)
                open.value = list
                val mine = Friends.me.value
                // Tunggu server mengakui keanggotaan sebelum membaca isi.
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
        col().document(list.id).update(
            mapOf(
                "members" to FieldValue.arrayUnion(mine),
                "names.$mine" to Friends.myName(),
                "photos.$mine" to Friends.myPhoto(),
            ),
        ).addOnSuccessListener {
            setPending(null)
            show(list.id)
        }.addOnFailureListener(::fail)
    }

    fun keyOf(track: Track): String =
        MessageDigest.getInstance("SHA-256").digest(Mirror.key(track).toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(20)

    /** false = tidak ada lagu yang bisa ditambahkan. */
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

    /** Pemilik: hapus playlist. Anggota lain: keluar. */
    fun leave(list: CollabList) {
        val mine = Friends.me.value ?: return
        val doc = col().document(list.id)
        if (list.owner == mine) {
            val batch = AurelyFirebase.firestore.batch()
            tracks.value.forEach { batch.delete(doc.collection("tracks").document(it.key)) }
            plays.value.forEach { batch.delete(doc.collection("plays").document(it.id)) }
            batch.delete(doc)
            close()
            batch.commit().addOnFailureListener(::fail)
        } else {
            close()
            doc.update(
                mapOf(
                    "members" to FieldValue.arrayRemove(mine),
                    "names.$mine" to FieldValue.delete(),
                    "photos.$mine" to FieldValue.delete(),
                    "act.$mine" to FieldValue.delete(),
                ),
            ).addOnFailureListener(::fail)
        }
    }

    /** Lagu dari playlist bareng yang didengar >= 30 detik dicatat di riwayat dan dihitung untuk streak. */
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
                if (members.size >= 2 && last != today && members.all { it == mine || act[it] == today }) {
                    update["streak"] = if (last == today - 1) (d.getLong("streak") ?: 0L) + 1 else 1L
                    update["streakDay"] = today
                }
                tx.update(doc, update)
            }
            null
        }.addOnFailureListener { Log.w(TAG, "Streak failed", it) }
    }
}
