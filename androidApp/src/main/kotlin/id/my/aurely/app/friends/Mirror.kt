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
import kotlinx.coroutines.tasks.await

/**
 * Menyamakan playlist bareng (`collabs/{id}`) dengan salinannya di Library, dua arah.
 * Lagu dicocokkan lewat judul + artis, karena salinan di Library mendapat ID baru.
 * "Dasar" = lagu yang ada di kedua sisi pada sinkron terakhir: hanya lagu itu yang boleh dianggap "dihapus".
 */
object Mirror {
    private const val TAG = "MvMirror"
    private const val UNLINKED = "-"
    private var started = false
    private val poke = MutableStateFlow(0)
    private val done = HashMap<String, String>()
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
                        runCatching { sync(app, mine, list) }.onFailure { Log.w(TAG, "Sync failed", it) }
                    }
                }
        }
    }

    /** Berbagi bareng dari Library: buka playlist bareng yang sudah tertaut, atau buat baru. Lagunya diunggah oleh [sync]. */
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

    private suspend fun sync(app: AurelyApp, mine: String, list: CollabList) {
        val prefs = links(app, mine)
        var localId = prefs.getString(list.id, null)
        if (localId == UNLINKED) return
        val repo = app.userPlaylistRepository
        val all = repo.playlists().first()
        var playlist: UserPlaylist? = all.firstOrNull { it.id == localId }
        // Salinan di Library dihapus pengguna: putuskan tautan, playlist bareng tidak disentuh.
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
            // Nama sama DAN ada lagu yang sama = salinan yang sudah dibawa sinkron akun; selain itu buat baru.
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
                // Lagu milik anggota lain tidak bisa dihapus dari sini: dikembalikan.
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
