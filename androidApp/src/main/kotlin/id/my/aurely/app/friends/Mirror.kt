package id.my.aurely.app.friends

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isLikedPlaylistId
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

object Mirror {
    private const val TAG = "MvMirror"
    private const val UNLINKED = "-"
    private var started = false
    private val poke = MutableStateFlow(0)
    private val done = HashMap<String, String>()
    private val lock = Mutex()
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }

    fun key(track: Track): String = "${track.title.trim().lowercase()}|${track.artistText.trim().lowercase()}"

    private fun links(app: AurelyApp, fid: String) = app.getSharedPreferences("mv_mirror_$fid", Context.MODE_PRIVATE)

    fun start(app: AurelyApp) {
        if (started) return
        started = true
        scope.launch {
            combine(Collabs.lists, app.userPlaylistRepository.playlistsShared, poke) { _, _, _ -> Unit }
                .conflate()
                .collect {
                    delay(2_000L)
                    val mine = Friends.me.value ?: return@collect
                    for (list in Collabs.lists.value) {
                        runCatching { lock.withLock { sync(app, mine, list) } }.onFailure { Log.w(TAG, "Sync failed", it) }
                    }
                }
        }
    }

    fun linked(app: AurelyApp, lists: List<CollabList>, playlistId: String): CollabList? {
        val mine = Friends.me.value ?: return null
        val prefs = links(app, mine)
        return lists.firstOrNull { prefs.getString(it.id, null) == playlistId }
    }

    fun ensure(app: AurelyApp, playlistId: String, name: String): String? {
        val mine = Friends.me.value ?: return null
        linked(app, Collabs.lists.value, playlistId)?.let { return it.id }
        var made: String? = null
        Collabs.create(
            name,
            openAfter = false,
            onId = {
                made = it
                links(app, mine).edit().putString(it, playlistId).apply()
            },
            onSaved = { poke.value++ },
        )
        return made
    }

    fun share(app: AurelyApp, playlistId: String, name: String) {
        val mine = Friends.me.value ?: return
        val prefs = links(app, mine)
        val existing = Collabs.lists.value.firstOrNull { prefs.getString(it.id, null) == playlistId }
        if (existing != null) {
            Friends.screen.value = "collab:${existing.id}"
            return
        }
        Collabs.create(name, onId = { prefs.edit().putString(it, playlistId).apply() }, onSaved = { poke.value++ })
    }

    /**
     * Pastikan semua lagu playlist bareng ada di playlist lokal, lalu putuskan tautannya
     * supaya sinkron tidak ikut menghapus lagu lokal saat isi di server dihapus.
     * false = belum aman, jangan hapus apa pun.
     */
    suspend fun detach(app: AurelyApp, mine: String, list: CollabList): Boolean =
        lock.withLock {
            val prefs = links(app, mine)
            if (prefs.getString(list.id, null) == UNLINKED) prefs.edit().remove(list.id).apply()
            done.remove(list.id)
            sync(app, mine, list)
            val localId = prefs.getString(list.id, null)
            val local = app.userPlaylistRepository.playlists().first().firstOrNull { it.id == localId } ?: return@withLock false
            val have = local.tracks.map { Collabs.keyOf(it) }.toSet()
            val remote =
                AurelyFirebase.firestore.collection("collabs").document(list.id).collection("tracks")
                    .get(Source.SERVER).await().documents
            if (remote.any { it.id !in have }) return@withLock false
            prefs.edit().putString(list.id, UNLINKED).remove("base_${list.id}").apply()
            true
        }

    private suspend fun sync(app: AurelyApp, mine: String, list: CollabList) {
        val prefs = links(app, mine)
        var localId = prefs.getString(list.id, null)
        if (localId == UNLINKED) return
        val repo = app.userPlaylistRepository
        val all = repo.playlists().first()
        var playlist: UserPlaylist? = all.firstOrNull { it.id == localId }
        if (localId != null && playlist == null) {
            prefs.edit().putString(list.id, UNLINKED).remove("base_${list.id}").apply()
            return
        }
        val signature = "${list.keys.sorted()}|${playlist?.tracks?.map(::key)}"
        if (playlist != null && done[list.id] == signature) return

        val doc = AurelyFirebase.firestore.collection("collabs").document(list.id)
        val remote =
            doc.collection("tracks").get(Source.SERVER).await().documents.mapNotNull { d ->
                val track = d.getString("data")?.let(Friends::decodeTrack) ?: return@mapNotNull null
                key(track) to Triple(d.id, d.getString("by").orEmpty(), track)
            }.toMap()

        if (playlist == null) {
            val taken = prefs.all.values.toSet()
            playlist = all.firstOrNull { p ->
                p.name == list.name && p.id !in taken && !isLikedPlaylistId(p.id) && p.tracks.any { key(it) in remote }
            } ?: when (val created = repo.create(list.name)) {
                is Outcome.Ok -> created.value
                is Outcome.Err -> return
            }
            localId = playlist.id
            prefs.edit().putString(list.id, localId).apply()
        }
        val target = playlist.id

        val base = prefs.getStringSet("base_${list.id}", emptySet()).orEmpty()
        val local = playlist.tracks.associateBy(::key)
        val next = HashSet<String>()

        var count = remote.size
        for ((k, track) in local) {
            if (k in remote) next += k
            if (k in remote || k in base || count >= 200) continue
            val data = Friends.encodeTrack(track) ?: continue
            val id = Collabs.keyOf(track)
            val batch = AurelyFirebase.firestore.batch()
            batch.set(doc.collection("tracks").document(id), mapOf("by" to mine, "data" to data, "at" to FieldValue.serverTimestamp()))
            batch.update(doc, "keys", FieldValue.arrayUnion(id))
            runCatching { batch.commit().await() }.onSuccess {
                next += k
                count++
            }.onFailure { Log.w(TAG, "Upload failed", it) }
        }

        val toLibrary = ArrayList<Track>()
        for ((k, entry) in remote) {
            if (k in local) continue
            val (id, by, track) = entry
            if (k !in base) {
                toLibrary += track
            } else if (list.owner == mine || by == mine) {
                val batch = AurelyFirebase.firestore.batch()
                batch.delete(doc.collection("tracks").document(id))
                batch.update(doc, "keys", FieldValue.arrayRemove(id))
                runCatching { batch.commit().await() }.onFailure { next += k }
            } else {
                toLibrary += track
            }
        }
        if (toLibrary.isNotEmpty() && repo.addTracks(target, toLibrary) is Outcome.Ok) toLibrary.forEach { next += key(it) }

        val gone = playlist.tracks.filter { key(it) in base && key(it) !in remote }.map { it.id.value }
        if (gone.isNotEmpty()) repo.removeTracks(target, gone)

        prefs.edit().putStringSet("base_${list.id}", next).apply()
        done[list.id] = signature
    }
}
