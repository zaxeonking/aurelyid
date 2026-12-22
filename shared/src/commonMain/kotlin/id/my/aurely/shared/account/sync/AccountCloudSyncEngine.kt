package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.library.ALBUM_PLAYLISTS_KEY
import id.my.aurely.shared.library.PODCAST_PLAYLISTS_KEY
import id.my.aurely.shared.library.parseAlbumIds
import id.my.aurely.shared.library.parsePodcastIds
import id.my.aurely.shared.search.FollowedArtist
import id.my.aurely.shared.search.FollowedArtistStore
import id.my.aurely.shared.search.artistNameKey
import id.my.aurely.shared.search.isFollowingArtist
import id.my.aurely.shared.search.followedWith
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

/**
 * First-login merge + automatic-cycle primitive. Sejak Langkah 4 (6.1.1) penghapusan ikut tersinkron: playlist lewat
 * batu nisan (`deleted = true` di cloud), lagu dan artis lewat perbandingan tiga arah lokal / cloud / snapshot unggahan
 * terakhir. Tidak ada DELETE dokumen ke cloud.
 * `my-liked` and `my-liked-podcasts` are ordinary canonical playlists; `mv_liked_tracks` stays unused in V1
 * to avoid representing the same liked track twice.
 */
/** Tahap sync untuk tampilan progres (popup login, bar atas, notifikasi). */
enum class SyncStep { ReadCloud, Merge, UploadPlaylists, UploadOthers, Finish }

/** [fraction] 0..1 untuk seluruh siklus sync. */
data class SyncProgress(val step: SyncStep, val fraction: Float)

class AccountCloudSyncEngine(
    private val api: AccountSyncTransport,
    private val playlists: UserPlaylistRepository,
    private val followedArtists: FollowedArtistStore,
    private val settingsStore: KeyValueStore,
    private val userId: suspend () -> String?,
    private val nowMs: () -> Long,
    /** Sync log pemutaran (Listening Recap); null = tidak ikut sync. */
    private val playLogSync: PlayLogCloudSync? = null,
    /** Dipanggil bila sync mengubah tanda podcast/album di perangkat ini. */
    private val onMarksChanged: suspend () -> Unit = {},
) {
    /** Satu siklus pada satu waktu (worker latar dan alur login tidak boleh berjalan bersamaan). */
    private val lock = Mutex()

    suspend fun syncOnce(onProgress: ((SyncProgress) -> Unit)? = null): AppResult<AccountCloudSyncReport> =
        lock.withLock { runSync(onProgress) }

    private suspend fun runSync(onProgress: ((SyncProgress) -> Unit)?): AppResult<AccountCloudSyncReport> {
        fun report(step: SyncStep, fraction: Float) {
            onProgress?.invoke(SyncProgress(step, fraction))
        }
        val uid = userId() ?: return Outcome.Err(MvError.BadResponse("account_session_missing"))
        report(SyncStep.ReadCloud, 0.03f)
        val cloudPlaylists = when (val r = api.fetchPlaylists()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> (r.value as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: return Outcome.Err(MvError.BadResponse("account_sync_invalid_playlists"))
        }
        report(SyncStep.ReadCloud, 0.10f)
        val cloudTracks = when (val r = api.fetchPlaylistTracks()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> (r.value as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: return Outcome.Err(MvError.BadResponse("account_sync_invalid_tracks"))
        }
        report(SyncStep.ReadCloud, 0.18f)
        val cloudArtists = when (val r = api.fetchFollowedArtists()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> (r.value as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: return Outcome.Err(MvError.BadResponse("account_sync_invalid_artists"))
        }
        report(SyncStep.ReadCloud, 0.22f)
        val cloudSettings = when (val r = api.fetchSettings()) {
            is Outcome.Err -> return r
            is Outcome.Ok -> (r.value as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: return Outcome.Err(MvError.BadResponse("account_sync_invalid_settings"))
        }

        report(SyncStep.Merge, 0.28f)
        val tracksByPlaylist = cloudTracks.groupBy { it.string("playlist_id") }
        var importedPlaylists = 0
        var importedTracks = 0
        var removedPlaylists = 0
        var removedTracks = 0

        // Langkah 4 (penghapusan lintas perangkat). [snapshot] = isi yang terakhir BERHASIL diunggah perangkat ini
        // (per uid). Tanpa snapshot (perangkat/akun baru) = gabung aditif seperti V1. Cloud kosong padahal snapshot
        // berisi = data cloud direset: snapshot diabaikan supaya data lokal tidak ikut terhapus.
        val snapshot = readSnapshot(uid)?.takeUnless { cloudPlaylists.isEmpty() && it.playlists.isNotEmpty() }
        val tombstoned = cloudPlaylists.filter { it.boolean("deleted") == true }.mapNotNull { it.string("playlist_id") }
        val livePlaylists = cloudPlaylists.filter { it.boolean("deleted") != true }
        val toTombstone = linkedSetOf<String>()

        // Batu nisan dari perangkat lain: hapus salinan lokal. Kecuali playlist lokal itu TIDAK ada di snapshot
        // (dibuat ulang / Urungkan sesudah dihapus): lokal menang dan batu nisan ditimpa saat unggah.
        for (id in tombstoned) {
            if (isBuiltInPlaylistId(id)) continue
            if (playlists.playlists().first().none { it.id == id }) continue
            if (snapshot != null && id !in snapshot.playlists) continue
            when (val r = playlists.delete(listOf(id))) {
                is Outcome.Ok -> removedPlaylists += r.value.size
                is Outcome.Err -> return r
            }
        }

        // Merge cloud -> local. Existing local playlist IDs win metadata; missing tracks are appended by identity.
        for (remote in livePlaylists.sortedByDescending { it.int("position") }) {
            val id = remote.string("playlist_id") ?: continue
            val incomingTracks = tracksByPlaylist[id].orEmpty().sortedBy { it.int("position") }.mapNotNull(::trackFromCloud)
            val current = playlists.playlists().first().firstOrNull { it.id == id }
            if (current == null) {
                if (!isBuiltInPlaylistId(id) && snapshot != null && id in snapshot.playlists) {
                    // Pernah tersinkron lalu tidak ada lagi di sini = dihapus di perangkat ini: pasang batu nisan.
                    toTombstone += id
                    continue
                }
                if (isBuiltInPlaylistId(id)) {
                    when (val result = playlists.addTracks(id, incomingTracks)) {
                        is Outcome.Ok -> { importedPlaylists++; importedTracks += result.value.added }
                        is Outcome.Err -> return result
                    }
                } else {
                    val candidate = UserPlaylist(
                        id = id,
                        name = remote.string("name") ?: continue,
                        createdAt = remote.long("created_at_ms") ?: nowMs(),
                        updatedAt = remote.long("updated_at_ms") ?: nowMs(),
                        tracks = emptyList(),
                        sourceId = remote.string("source_id"),
                        pinned = remote.boolean("pinned") ?: false,
                    )
                    when (val restored = playlists.restore(candidate)) {
                        is Outcome.Ok -> {
                            importedPlaylists++
                            when (val result = playlists.addTracks(id, incomingTracks)) {
                                is Outcome.Ok -> importedTracks += result.value.added
                                is Outcome.Err -> return result
                            }
                        }
                        is Outcome.Err -> Unit // Name/limit conflict: retain cloud copy; never overwrite another local list.
                    }
                }
            } else {
                val snapTracks = snapshot?.playlists?.get(id)
                val known = current.tracks.mapTo(hashSetOf(), ::trackIdentity)
                // Lagu cloud yang tidak ada di sini tetapi ADA di snapshot = dibuang di perangkat ini: jangan ditambah lagi.
                val missing = incomingTracks.filter { val k = trackIdentity(it); k !in known && (snapTracks == null || k !in snapTracks) }
                if (missing.isNotEmpty()) when (val result = playlists.addTracks(id, missing)) {
                    is Outcome.Ok -> importedTracks += result.value.added
                    is Outcome.Err -> return result
                }
                // Lagu lokal yang ada di snapshot tetapi hilang dari cloud = dibuang di perangkat lain: buang juga di sini.
                // Hanya bila dokumen cloud benar-benar memuat daftar lagu (bukan metadata yang lagunya belum terunggah).
                if (snapTracks != null && remote.boolean("tracks_known") != false) {
                    val cloudKeys = incomingTracks.mapTo(hashSetOf(), ::trackIdentity)
                    val gone = current.tracks
                        .filter { val k = trackIdentity(it); k in snapTracks && k !in cloudKeys }
                        .map { it.id.value }
                        .distinct()
                    if (gone.isNotEmpty()) when (val result = playlists.removeTracks(id, gone)) {
                        is Outcome.Ok -> removedTracks += result.value
                        is Outcome.Err -> Unit // Missing: sudah terhapus lewat jalan lain.
                    }
                }
            }
        }

        // Merge followed artists by the app's canonical ID/name identity, preserving the local follow timestamp.
        // Sama dengan lagu: snapshot membedakan "batal ikuti di sini" dari "batal ikuti di perangkat lain".
        val localFollowed = followedArtists.read()
        val remoteFollowed = cloudArtists.mapNotNull(::artistFromCloud)
        val snapArtists = snapshot?.artists
        var mergedFollowed = localFollowed
        if (snapArtists != null) {
            val remoteKeys = remoteFollowed.mapTo(hashSetOf()) { artistKey(it.artist) }
            mergedFollowed = mergedFollowed.filterNot { val k = artistKey(it.artist); k in snapArtists && k !in remoteKeys }
        }
        for (artist in remoteFollowed) {
            if (snapArtists != null && artistKey(artist.artist) in snapArtists && !isFollowingArtist(localFollowed, artist.artist)) continue
            mergedFollowed = followedWith(mergedFollowed, artist.artist, artist.followedAtMs)
        }
        if (mergedFollowed != localFollowed) followedArtists.write(mergedFollowed)

        report(SyncStep.Merge, 0.40f)
        // Upload the merged snapshot. The liked playlists remain in mv_playlists/mv_playlist_tracks.
        val mergedPlaylists = playlists.playlists().first()
        val playlistRows = buildJsonArray {
            mergedPlaylists.forEachIndexed { index, p ->
                add(buildJsonObject {
                    put("user_id", uid); put("playlist_id", p.id); put("name", p.name); put("position", index)
                    put("created_at_ms", p.createdAt); put("updated_at_ms", p.updatedAt)
                    if (p.sourceId == null) put("source_id", JsonNull) else put("source_id", p.sourceId)
                    put("pinned", p.pinned); put("deleted", false); put("revision", 1)
                })
            }
            toTombstone.forEach { id ->
                add(buildJsonObject {
                    put("user_id", uid); put("playlist_id", id); put("deleted", true)
                    put("deleted_at_ms", nowMs()); put("revision", 1)
                })
            }
        }
        report(SyncStep.UploadPlaylists, 0.42f)
        // Kegagalan unggah TIDAK menghentikan siklus: sisanya tetap diunggah, lalu galat dilaporkan di akhir (tanpa snapshot).
        var uploadFailure: MvError? = null
        when (val r = api.upsertPlaylists(playlistRows)) { is Outcome.Err -> uploadFailure = r.error; is Outcome.Ok -> Unit }

        val trackRows = buildJsonArray {
            mergedPlaylists.forEach { p ->
                p.tracks.forEachIndexed { index, t ->
                    add(buildJsonObject {
                        put("user_id", uid); put("playlist_id", p.id); put("position", index)
                        put("track_id", t.id.value); put("title", t.title); put("artist_text", t.artistText)
                        put("album", t.album)
                        if (t.durationSeconds == null) put("duration_seconds", JsonNull) else put("duration_seconds", t.durationSeconds)
                        if (t.coverUrl == null) put("cover_url", JsonNull) else put("cover_url", t.coverUrl)
                        if (t.externalUrl == null) put("external_url", JsonNull) else put("external_url", t.externalUrl)
                        if (t.isrc == null) put("isrc", JsonNull) else put("isrc", t.isrc)
                        put("revision", 1)
                    })
                }
            }
        }
        api.setUploadProgress { d, t -> report(SyncStep.UploadPlaylists, 0.45f + 0.35f * (if (t <= 0) 1f else d.toFloat() / t)) }
        try {
            when (val r = api.upsertPlaylistTracks(trackRows)) { is Outcome.Err -> if (uploadFailure == null) uploadFailure = r.error; is Outcome.Ok -> Unit }
        } finally {
            api.setUploadProgress(null)
        }
        report(SyncStep.UploadOthers, 0.84f)

        val artistRows = buildJsonArray {
            mergedFollowed.forEach { f -> add(buildJsonObject {
                put("user_id", uid); put("artist_id", f.artist.id); put("name", f.artist.name)
                if (f.artist.pictureUrl == null) put("image_url", JsonNull) else put("image_url", f.artist.pictureUrl)
                put("followed_at_ms", f.followedAtMs); put("revision", 1)
            }) }
        }
        when (val r = api.upsertFollowedArtists(artistRows)) { is Outcome.Err -> return r; is Outcome.Ok -> Unit }

        // Only a strict allowlist of non-secret preferences is synced. Initial merge prefers cloud when present;
        // later cycles detect which side changed since the last successful merge. Concurrent edits prefer local.
        val settingsResult = mergeSettings(uid, cloudSettings)
        if (settingsResult is Outcome.Err) return settingsResult
        report(SyncStep.Finish, 0.95f)
        // Ada playlist yang gagal terunggah: snapshot TIDAK ditulis (isinya akan dibaca sebagai "sudah tersinkron").
        val failed = uploadFailure
        if (failed != null) return Outcome.Err(failed)

        // Snapshot = PERSIS yang barusan diunggah (bukan baca ulang lokal): perubahan lokal yang terjadi sesudah unggah
        // tidak boleh masuk snapshot, kalau tidak siklus berikutnya mengira itu dihapus di perangkat lain.
        val snapshotResult = writeSnapshot(
            uid,
            SyncSnapshot(
                playlists = mergedPlaylists.associate { p -> p.id to p.tracks.mapTo(hashSetOf(), ::trackIdentity) },
                artists = mergedFollowed.mapTo(hashSetOf()) { artistKey(it.artist) },
            ),
        )
        if (snapshotResult is Outcome.Err) return snapshotResult

        // Log pemutaran (Listening Recap) menyusul sesudah playlist: kegagalannya dilaporkan, tetapi playlist sudah aman.
        playLogSync?.let {
            when (val r = it.sync(uid)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }

        return Outcome.Ok(
            AccountCloudSyncReport(
                mergedPlaylists.size, importedPlaylists, importedTracks, mergedFollowed.size, removedPlaylists, removedTracks,
            ),
        )
    }

    private suspend fun mergeSettings(uid: String, cloudRows: List<JsonObject>): AppResult<Unit> {
        val cloud = cloudRows.mapNotNull { row ->
            val key = row.string("setting_key") ?: return@mapNotNull null
            val value = row["value_json"] ?: return@mapNotNull null
            val raw = (value as? JsonPrimitive)?.contentOrNull ?: value.toString()
            key to raw
        }.toMap()
        val local = ALLOWED_SETTINGS.mapNotNull { key -> settingsStore.get(key)?.let { key to it } }.toMap()
        val previous = runCatching { Json.parseToJsonElement(settingsStore.get(SETTINGS_SNAPSHOT_KEY).orEmpty()).jsonObject }.getOrNull().orEmpty()
        val winners = linkedMapOf<String, String>()
        for (key in ALLOWED_SETTINGS) {
            val localValue = local[key]
            val cloudValue = cloud[key]
            val prior = previous[key] as? JsonObject
            val winner = if (prior == null) {
                cloudValue ?: localValue
            } else {
                val previousLocal = (prior["local"] as? JsonPrimitive)?.contentOrNull
                val previousCloud = (prior["cloud"] as? JsonPrimitive)?.contentOrNull
                val localChanged = localValue != previousLocal
                val cloudChanged = cloudValue != previousCloud
                when {
                    localValue == cloudValue -> localValue ?: cloudValue
                    localChanged && !cloudChanged -> localValue ?: cloudValue
                    cloudChanged && !localChanged -> cloudValue ?: localValue
                    localChanged && cloudChanged -> localValue ?: cloudValue
                    else -> cloudValue ?: localValue
                }
            }
            if (winner != null) winners[key] = winner
        }
        // Tanda podcast/album digabung per id, bukan "satu nilai menang" seperti pengaturan.
        val markBases = linkedMapOf<String, String>()
        var marksChanged = false
        for ((key, parse) in MARK_SETTINGS) {
            val localRaw = settingsStore.get(key)
            val cloudRaw = cloud[key]
            if (localRaw == null && cloudRaw == null) continue
            val baseKey = "$MARKS_BASE_PREFIX$uid:$key"
            val localIds = localRaw?.let(parse)
            val merged = mergeMarks(localIds, cloudRaw?.let(parse), parse(settingsStore.get(baseKey)))
            val encoded = JsonArray(merged.map { JsonPrimitive(it) }).toString()
            if (merged != localIds.orEmpty()) {
                when (val result = settingsStore.set(key, encoded)) {
                    is Outcome.Err -> return result
                    is Outcome.Ok -> marksChanged = true
                }
            }
            winners[key] = encoded
            markBases[baseKey] = encoded
        }
        if (marksChanged) onMarksChanged()
        for ((key, value) in winners) {
            if (key !in MARK_SETTINGS && local[key] != value) when (val result = settingsStore.set(key, value)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> Unit
            }
        }
        val rows = buildJsonArray {
            winners.forEach { (key, value) -> add(buildJsonObject {
                put("user_id", uid); put("setting_key", key); put("value_json", JsonPrimitive(value))
                put("updated_at_ms", nowMs()); put("revision", 1)
            }) }
        }
        when (val result = api.upsertSettings(rows)) {
            is Outcome.Err -> return result
            is Outcome.Ok -> Unit
        }
        // Dasar gabungan baru disimpan hanya sesudah unggah berhasil.
        for ((key, value) in markBases) {
            when (val result = settingsStore.set(key, value)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> Unit
            }
        }
        val snapshot = buildJsonObject {
            winners.forEach { (key, value) -> put(key, buildJsonObject { put("local", value); put("cloud", value) }) }
        }
        return settingsStore.set(SETTINGS_SNAPSHOT_KEY, snapshot.toString())
    }

    private class SyncSnapshot(val playlists: Map<String, Set<String>>, val artists: Set<String>)

    private suspend fun readSnapshot(uid: String): SyncSnapshot? = runCatching {
        val o = Json.parseToJsonElement(settingsStore.get(snapshotKey(uid)) ?: return null).jsonObject
        val pl = o["playlists"]!!.jsonObject.mapValues { (_, v) -> v.jsonArray.mapTo(hashSetOf()) { it.jsonPrimitive.content } }
        SyncSnapshot(pl, o["artists"]!!.jsonArray.mapTo(hashSetOf()) { it.jsonPrimitive.content })
    }.getOrNull()

    private suspend fun writeSnapshot(uid: String, snap: SyncSnapshot): AppResult<Unit> {
        val o = buildJsonObject {
            put("playlists", buildJsonObject {
                snap.playlists.forEach { (id, keys) -> put(id, JsonArray(keys.map { JsonPrimitive(it) })) }
            })
            put("artists", JsonArray(snap.artists.map { JsonPrimitive(it) }))
        }
        return settingsStore.set(snapshotKey(uid), o.toString())
    }

    /** Kunci "artis yang sama" untuk snapshot: nama (lintas sumber, sama seperti `followedWith`), atau id bila nama kosong. */
    private fun artistKey(a: Artist): String = artistNameKey(a.name).ifEmpty { "id:" + a.id }

    private fun snapshotKey(uid: String) = "$SNAPSHOT_KEY_PREFIX$uid"

    private fun trackFromCloud(o: JsonObject): Track? {
        val id = o.string("track_id") ?: return null
        val title = o.string("title") ?: return null
        return Track(
            id = TrackId(id), title = title, artistText = o.string("artist_text").orEmpty(), album = o.string("album").orEmpty(),
            durationSeconds = o.int("duration_seconds"), coverUrl = o.string("cover_url"),
            externalUrl = o.string("external_url"), isrc = o.string("isrc"),
        )
    }

    private fun artistFromCloud(o: JsonObject): FollowedArtist? {
        val id = o.string("artist_id") ?: return null
        val name = o.string("name") ?: return null
        val fans = o.long("fans") ?: 0L
        return FollowedArtist(Artist(id, name, o.string("image_url"), fans), o.long("followed_at_ms") ?: 0L)
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.takeIf { it.isString }?.content
    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.int(key: String): Int = this[key]?.jsonPrimitive?.intOrNull ?: 0
    private fun JsonObject.boolean(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull

    private companion object {
        const val SETTINGS_SNAPSHOT_KEY = "mv:account-sync:settings-snapshot:v1"
        const val SNAPSHOT_KEY_PREFIX = "mv:account-sync:snapshot:v1:"
        /** Awalan `mv2:` di luar daftar cadangan: dasar gabungan tidak boleh pindah lewat Backup. */
        const val MARKS_BASE_PREFIX = "mv2:account-marks-base:v1:"
        val MARK_SETTINGS: Map<String, (String?) -> Set<String>> = mapOf(
            PODCAST_PLAYLISTS_KEY to ::parsePodcastIds,
            ALBUM_PLAYLISTS_KEY to ::parseAlbumIds,
        )
        val ALLOWED_SETTINGS = listOf(
            "aurely:theme:v2", "aurely:theme:v1", "aurely:theme:saved:v1",
            "aurely:reduce-motion:v1", "aurely:appearance:v1",
            "aurely:eq:v1", "aurely:eq:presets:v1", "mv2:speed:v1",
            "aurely:smart-shuffle:v1", "aurely:radio:v1", "aurely:engine:v1",
            "aurely:library-prefs:v1", "aurely:playlist-prefs:v1", "aurely:download-settings:v1",
        )
    }
}

data class AccountCloudSyncReport(
    val playlistsOnDevice: Int,
    val importedPlaylists: Int,
    val importedTracks: Int,
    val followedArtists: Int,
    val removedPlaylists: Int = 0,
    val removedTracks: Int = 0,
)
