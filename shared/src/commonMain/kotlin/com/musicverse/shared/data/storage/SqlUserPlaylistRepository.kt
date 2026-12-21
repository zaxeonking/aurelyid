package com.musicverse.shared.data.storage

import app.cash.sqldelight.coroutines.asFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.id.IdGenerator
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_NAME
import com.musicverse.shared.domain.playlist.LIKED_NAME
import com.musicverse.shared.domain.playlist.MAX_PODCAST_EPISODE_MARKS
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLISTS
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.PODCAST_EPISODES_KEY
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.TransferResult
import com.musicverse.shared.domain.playlist.USER_PLAYLIST_ID_PREFIX
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylistSummary
import com.musicverse.shared.domain.playlist.addTrackToUserPlaylist
import com.musicverse.shared.domain.playlist.addTracksToUserPlaylist
import com.musicverse.shared.domain.playlist.cleanPlaylistName
import com.musicverse.shared.domain.playlist.ensureLiked
import com.musicverse.shared.domain.playlist.ensureLikedPodcasts
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.asPodcastEpisode
import com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack
import com.musicverse.shared.domain.playlist.moveTrackInUserPlaylist
import com.musicverse.shared.domain.playlist.pinUserPlaylist
import com.musicverse.shared.domain.playlist.removeTracksFromUserPlaylist
import com.musicverse.shared.domain.playlist.renameUserPlaylist
import com.musicverse.shared.domain.playlist.toggleLikeInUserPlaylist
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.playlist.transferUserTracks
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.playlistNameKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

private data class PlaylistRow(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceId: String?,
    val pinned: Boolean,
)

private fun failure(error: StorageError): Outcome.Err<MvError> = Outcome.Err(MvError.Storage(error))

/**
 * [UserPlaylistRepository] di atas SQLDelight. Aturan per operasi = fungsi murni `domain/playlist/UserPlaylistOps.kt`
 * (port `myPlaylistStorage.ts`); kelas ini hanya memuat, memanggil fungsi murni, lalu menyimpan. Urutan pemeriksaan
 * sama dengan legacy (mis. rename: dilindungi, lalu nama tak valid, baru "tidak ada"). Tiap operasi satu transaksi dan
 * menyentuh baris `user_playlist` (supaya [playlists] menyala ulang).
 *
 * Penyimpanan lagu: perubahan di akhir = sisip baris baru; perubahan lain (hapus, pindah, suka) = tulis ulang urutan
 * (maks. 1.000 baris; belum dioptimalkan, tidak perlu selama playlist sebesar batas legacy).
 */
class SqlUserPlaylistRepository(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val shareScope: CoroutineScope? = null,
) : UserPlaylistRepository {
    private val q get() = db.userPlaylistQueries

    override fun playlists(): Flow<List<UserPlaylist>> =
        q
            .selectPlaylistRows { id, name, created, updated, source, pinned ->
                PlaylistRow(id, name, created, updated, source, pinned)
            }.asFlow()
            .map { query ->
                withContext(dispatchers.io) {
                    val now = clock.nowMs()
                    ensureLikedPodcasts(ensureLiked(assemble(query.executeAsList()), now), now)
                }
            }

    override val playlistsShared: Flow<List<UserPlaylist>> by lazy {
        val scope = shareScope
        if (scope == null) {
            playlists()
        } else {
            playlists().distinctUntilChanged().shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)
        }
    }

    private class SummaryRow(
        val id: String,
        val name: String,
        val createdAt: Long,
        val updatedAt: Long,
        val sourceId: String?,
        val pinned: Boolean,
        val count: Int,
    )

    private fun summariesFlow(): Flow<List<UserPlaylistSummary>> =
        q
            .selectPlaylistSummaries { id, name, created, updated, source, pinned, count ->
                SummaryRow(id, name, created, updated, source, pinned, count.toInt())
            }.asFlow()
            .map { query ->
                withContext(dispatchers.io) {
                    val rows = query.executeAsList()
                    val now = clock.nowMs()
                    // Pakai aturan murni yang sama (Lagu Disukai di depan, dst.) pada cangkang tanpa lagu.
                    val shells = rows.map { UserPlaylist(it.id, it.name, it.createdAt, it.updatedAt, emptyList(), it.sourceId, it.pinned) }
                    val byId = rows.associateBy { it.id }
                    ensureLikedPodcasts(ensureLiked(shells, now), now).map { p ->
                        val r = byId[p.id]
                        val covers = if (r == null || r.count == 0) emptyList() else q.selectFirstCovers(p.id).executeAsList().filterNotNull()
                        UserPlaylistSummary(p.id, p.name, p.createdAt, p.updatedAt, p.sourceId, p.pinned, r?.count ?: 0, covers)
                    }
                }
            }

    override val playlistSummaries: Flow<List<UserPlaylistSummary>> by lazy {
        val scope = shareScope
        if (scope == null) {
            summariesFlow()
        } else {
            summariesFlow().distinctUntilChanged().shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)
        }
    }

    override fun playlist(id: String): Flow<UserPlaylist?> =
        q
            .selectPlaylistRowById(id) { rowId, name, created, updated, source, pinned ->
                PlaylistRow(rowId, name, created, updated, source, pinned)
            }.asFlow()
            .map { query ->
                withContext(dispatchers.io) {
                    val now = clock.nowMs()
                    val stored = query.executeAsOneOrNull()?.let { assemble(listOf(it)) }.orEmpty()
                    // Aturan yang sama dengan daftar penuh: Lagu Disukai / Podcast Disukai selalu ada walau belum tersimpan.
                    ensureLikedPodcasts(ensureLiked(stored, now), now).firstOrNull { it.id == id }
                }
            }

    private fun likedIdentitiesFlow(): Flow<Set<String>> =
        q
            .selectLikedKeys { trackId, url -> com.musicverse.shared.domain.playlist.trackIdentity(trackId, url) }
            .asFlow()
            .map { query -> withContext(dispatchers.io) { query.executeAsList().toHashSet() as Set<String> } }

    override val likedIdentities: Flow<Set<String>> by lazy {
        val scope = shareScope
        if (scope == null) {
            likedIdentitiesFlow()
        } else {
            likedIdentitiesFlow().distinctUntilChanged().shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)
        }
    }

    override suspend fun playlistTracks(id: String): List<Track> =
        withContext(dispatchers.io) { q.selectUserTracks(id, ::trackOf).executeAsList() }

    override suspend fun create(
        name: String,
        sourceId: String?,
    ): AppResult<UserPlaylist> =
        tx {
            val clean = cleanPlaylistName(name) ?: return@tx failure(StorageError.Invalid)
            if (nameTaken(clean, exceptId = null)) return@tx failure(StorageError.DuplicateName)
            if (q.countPlaylists().executeAsOne() >= MAX_USER_PLAYLISTS) return@tx failure(StorageError.Limit)
            val now = clock.nowMs()
            val playlist =
                UserPlaylist(
                    id = "$USER_PLAYLIST_ID_PREFIX${ids.newId()}",
                    name = clean,
                    createdAt = now,
                    updatedAt = now,
                    tracks = emptyList(),
                    sourceId = sourceId?.takeIf { it.isNotEmpty() },
                    pinned = false,
                )
            insertAtFront(playlist)
            Outcome.Ok(playlist)
        }

    override suspend fun rename(
        id: String,
        name: String,
    ): AppResult<UserPlaylist> =
        tx {
            if (isBuiltInPlaylistId(id)) return@tx failure(StorageError.Protected)
            val clean = cleanPlaylistName(name) ?: return@tx failure(StorageError.Invalid)
            val playlist = load(id) ?: return@tx failure(StorageError.Missing)
            if (nameTaken(clean, exceptId = id)) return@tx failure(StorageError.DuplicateName)
            when (val result = renameUserPlaylist(playlist, name, clock.nowMs())) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    q.updateName(result.value.name, result.value.updatedAt, id)
                    Outcome.Ok(result.value)
                }
            }
        }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ): AppResult<UserPlaylist> =
        tx {
            if (isBuiltInPlaylistId(id)) return@tx failure(StorageError.Protected)
            val playlist = load(id) ?: return@tx failure(StorageError.Missing)
            when (val result = pinUserPlaylist(playlist, pinned)) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    q.updatePinned(pinned, id)
                    Outcome.Ok(result.value)
                }
            }
        }

    override suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>> =
        tx {
            val wanted = ids.filterNot { isBuiltInPlaylistId(it) }.toSet()
            val removed = assemble(rows().filter { it.id in wanted })
            if (removed.isEmpty()) {
                val protectedOnly = ids.isNotEmpty() && ids.all { isBuiltInPlaylistId(it) }
                return@tx failure(if (protectedOnly) StorageError.Protected else StorageError.Missing)
            }
            for (p in removed) deleteRows(p.id)
            Outcome.Ok(removed)
        }

    override suspend fun restore(playlist: UserPlaylist): AppResult<UserPlaylist> =
        tx {
            if (isBuiltInPlaylistId(playlist.id)) return@tx failure(StorageError.Protected)
            if (q.existsPlaylist(playlist.id).executeAsOne() > 0L) return@tx Outcome.Ok(playlist)
            if (nameTaken(playlist.name, exceptId = playlist.id)) return@tx failure(StorageError.DuplicateName)
            if (q.countPlaylists().executeAsOne() >= MAX_USER_PLAYLISTS) return@tx failure(StorageError.Limit)
            insertAtFront(playlist)
            Outcome.Ok(playlist)
        }

    /**
     * Hati di pemutar/geser: episode podcast masuk "Liked Podcasts", lagu biasa ke "Liked Songs". Episode dikenali dari id
     * `ytpod:` ATAU dari identitasnya ([knownEpisodeIdentities]) bila id-nya sudah berganti setelah diunduh. Episode yang
     * SUDAH ada di "Liked Podcasts" dibatalkan di sana, bukan disukai lagi di Liked Songs. Like lama episode di Liked Songs
     * dipindah dulu ([moveEpisodesToLikedPodcasts]) supaya ketukan berikutnya membatalkan di tempat yang benar.
     */
    override suspend fun toggleLike(track: Track): AppResult<Boolean> =
        tx {
            val now = clock.nowMs()
            val identity = trackIdentity(track)
            if (isPodcastEpisodeTrack(track)) rememberEpisodes(listOf(track))
            moveEpisodesToLikedPodcasts(now)
            val inLikedPodcasts = load(LIKED_PODCASTS_ID)?.tracks.orEmpty().any { trackIdentity(it) == identity }
            val isEpisode = inLikedPodcasts || isPodcastEpisodeTrack(track) || identity in knownEpisodeIdentities()
            val targetId = if (isEpisode) LIKED_PODCASTS_ID else LIKED_ID
            val targetName = if (targetId == LIKED_PODCASTS_ID) LIKED_PODCASTS_NAME else LIKED_NAME
            val stored = load(targetId)
            val base = stored ?: UserPlaylist(targetId, targetName, now, now, emptyList(), null, false)
            when (val result = toggleLikeInUserPlaylist(base, track, now) { ids.newId() }) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    val (next, liked) = result.value
                    if (stored == null) {
                        insertAtFront(next.copy(tracks = emptyList()))
                    } else {
                        q.setUpdatedAt(next.updatedAt, targetId)
                    }
                    rewriteTracks(targetId, next.tracks)
                    Outcome.Ok(liked)
                }
            }
        }

    override suspend fun episodeIdentities(): Set<String> = withContext(dispatchers.io) { knownEpisodeIdentities() }

    override suspend fun isPodcastLike(track: Track): Boolean =
        withContext(dispatchers.io) { isPodcastEpisodeTrack(track) || trackIdentity(track) in knownEpisodeIdentities() }

    override suspend fun markEpisodes(tracks: List<Track>): AppResult<Unit> =
        tx {
            rememberEpisodes(tracks)
            Outcome.Ok(Unit)
        }

    override suspend fun restoreEpisodeIds(podcastPlaylistIds: Set<String>): AppResult<Int> =
        tx {
            var restored = 0
            for (id in podcastPlaylistIds) {
                val playlist = load(id) ?: continue
                val used = playlist.tracks.mapTo(HashSet()) { it.id.value }
                val fixedAll = ArrayList<Track>()
                val newlyKnown = ArrayList<Track>()
                for (t in playlist.tracks) {
                    val fixed = t.asPodcastEpisode()
                    if (fixed.id == t.id || fixed.id.value in used) {
                        fixedAll += t
                    } else {
                        used += fixed.id.value
                        fixedAll += fixed
                        newlyKnown += fixed
                        restored++
                    }
                }
                if (newlyKnown.isNotEmpty()) {
                    rememberEpisodes(newlyKnown)
                    rewriteTracks(id, fixedAll)
                }
            }
            Outcome.Ok(restored)
        }

    override suspend fun moveLikedEpisodes(): AppResult<Int> = tx { Outcome.Ok(moveEpisodesToLikedPodcasts(clock.nowMs())) }

    /**
     * Identitas ([trackIdentity]) semua episode yang diketahui: yang dicatat ([PODCAST_EPISODES_KEY]), yang pernah diputar
     * berid `ytpod:` (log putar + "Baru diputar"), dan isi "Liked Podcasts".
     */
    private fun knownEpisodeIdentities(): Set<String> {
        val out = HashSet<String>()
        out += readEpisodeMarks()
        for (pair in db.historyQueries.selectEpisodePlays { trackId, externalUrl -> trackId to externalUrl }.executeAsList()) {
            out += trackIdentity(pair.first, pair.second)
        }
        load(LIKED_PODCASTS_ID)?.tracks.orEmpty().forEach { out += trackIdentity(it) }
        return out
    }

    private fun readEpisodeMarks(): List<String> {
        val raw = db.kvQueries.selectValue(PODCAST_EPISODES_KEY).executeAsOneOrNull() ?: return emptyList()
        val array =
            try {
                Json.parseToJsonElement(raw) as? JsonArray
            } catch (_: Exception) {
                null
            } ?: return emptyList()
        return array.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { c -> c.isNotEmpty() } }
    }

    /** Catat identitas episode `ytpod:` di [tracks]; yang sudah tercatat dilewati, yang paling lama dibuang di atas batas. */
    private fun rememberEpisodes(tracks: List<Track>) {
        val fresh = tracks.filter { isPodcastEpisodeTrack(it) }.map { trackIdentity(it) }
        if (fresh.isEmpty()) return
        val marks = LinkedHashSet(readEpisodeMarks())
        if (!marks.addAll(fresh)) return
        val kept = marks.toList().takeLast(MAX_PODCAST_EPISODE_MARKS)
        db.kvQueries.upsert(PODCAST_EPISODES_KEY, JsonArray(kept.map { JsonPrimitive(it) }).toString())
    }

    /**
     * Like lama: episode yang tersimpan di "Liked Songs" dipindah ke "Liked Podcasts". Urutan relatif terjaga dan
     * yang dipindah ditaruh di atas; yang sudah ada di tujuan hanya dibuang dari Liked Songs. Bila tujuan penuh,
     * sisanya tetap di Liked Songs. Nilai = jumlah episode yang keluar dari Liked Songs.
     */
    private fun moveEpisodesToLikedPodcasts(now: Long): Int {
        val songs = load(LIKED_ID) ?: return 0
        if (songs.tracks.isEmpty()) return 0
        val known = knownEpisodeIdentities()
        val episodes = songs.tracks.filter { trackIdentity(it) in known || isPodcastEpisodeTrack(it) }
        if (episodes.isEmpty()) return 0
        val podcasts = loadOrLiked(LIKED_PODCASTS_ID) ?: return 0
        val have = podcasts.tracks.mapTo(HashSet()) { trackIdentity(it) }
        var room = MAX_USER_PLAYLIST_TRACKS - podcasts.tracks.size
        val toAdd = ArrayList<Track>()
        val leaving = HashSet<String>()
        for (t in episodes) {
            val id = trackIdentity(t)
            if (id in have) {
                leaving += t.id.value
            } else if (room > 0) {
                have += id
                room--
                toAdd += t
                leaving += t.id.value
            }
        }
        if (leaving.isEmpty()) return 0
        if (toAdd.isNotEmpty()) {
            rewriteTracks(LIKED_PODCASTS_ID, toAdd + podcasts.tracks)
            q.setUpdatedAt(now, LIKED_PODCASTS_ID)
        }
        rewriteTracks(LIKED_ID, songs.tracks.filter { it.id.value !in leaving })
        q.setUpdatedAt(now, LIKED_ID)
        return leaving.size
    }

    override suspend fun addTrack(
        id: String,
        track: Track,
    ): AppResult<Unit> =
        tx {
            val playlist = loadOrLiked(id) ?: return@tx failure(StorageError.Missing)
            // Id `ytpod:` hilang saat disalin ke playlist (id baru): catat identitasnya SEKARANG supaya episode ini tetap dikenali.
            rememberEpisodes(listOf(track))
            when (val result = addTrackToUserPlaylist(playlist, track, clock.nowMs()) { ids.newId() }) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    appendTracks(id, result.value.tracks.drop(playlist.tracks.size), playlist.tracks.size)
                    q.setUpdatedAt(result.value.updatedAt, id)
                    Outcome.Ok(Unit)
                }
            }
        }

    override suspend fun addTracks(
        id: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> =
        tx {
            val playlist = loadOrLiked(id) ?: return@tx failure(StorageError.Missing)
            rememberEpisodes(tracks)
            val (next, result) = addTracksToUserPlaylist(playlist, tracks, clock.nowMs()) { ids.newId() }
            if (result.added > 0) {
                appendTracks(id, next.tracks.drop(playlist.tracks.size), playlist.tracks.size)
                q.setUpdatedAt(next.updatedAt, id)
            }
            Outcome.Ok(result)
        }

    override suspend fun fillMissingCovers(
        id: String,
        covers: Map<String, String>,
    ): AppResult<Int> =
        tx {
            if (covers.isEmpty()) return@tx Outcome.Ok(0)
            val playlist = load(id) ?: return@tx failure(StorageError.Missing)
            var filled = 0
            val next =
                playlist.tracks.map { t ->
                    val url = if (t.coverUrl.isNullOrBlank()) covers[trackIdentity(t)] else null
                    if (url != null) {
                        filled++
                        t.copy(coverUrl = url)
                    } else {
                        t
                    }
                }
            if (filled > 0) rewriteTracks(id, next)
            Outcome.Ok(filled)
        }

    override suspend fun removeTracks(
        id: String,
        trackIds: List<String>,
    ): AppResult<Int> =
        tx {
            val playlist = load(id) ?: return@tx failure(StorageError.Missing)
            when (val result = removeTracksFromUserPlaylist(playlist, trackIds.toSet(), clock.nowMs())) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    val (next, removed) = result.value
                    rewriteTracks(id, next.tracks)
                    q.setUpdatedAt(next.updatedAt, id)
                    Outcome.Ok(removed)
                }
            }
        }

    override suspend fun moveTrack(
        id: String,
        from: Int,
        to: Int,
    ): AppResult<Unit> =
        tx {
            val playlist = load(id) ?: return@tx failure(StorageError.Missing)
            when (val result = moveTrackInUserPlaylist(playlist, from, to, clock.nowMs())) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    if (result.value !== playlist) {
                        rewriteTracks(id, result.value.tracks)
                        q.setUpdatedAt(result.value.updatedAt, id)
                    }
                    Outcome.Ok(Unit)
                }
            }
        }

    override suspend fun transfer(
        fromId: String,
        toId: String,
        trackIds: List<String>?,
        mode: TransferMode,
    ): AppResult<TransferResult> =
        tx {
            if (fromId == toId) return@tx failure(StorageError.Invalid)
            val from = loadOrLiked(fromId)
            val to = loadOrLiked(toId)
            if (from == null || to == null) return@tx failure(StorageError.Missing)
            when (val result = transferUserTracks(from, to, trackIds?.toSet(), mode, clock.nowMs()) { ids.newId() }) {
                is Outcome.Err -> failure(result.error)
                is Outcome.Ok -> {
                    val outcome = result.value
                    if (outcome.to !== to) {
                        appendTracks(toId, outcome.to.tracks.drop(to.tracks.size), to.tracks.size)
                        q.setUpdatedAt(outcome.to.updatedAt, toId)
                    }
                    if (outcome.from !== from) {
                        rewriteTracks(fromId, outcome.from.tracks)
                        q.setUpdatedAt(outcome.from.updatedAt, fromId)
                    }
                    Outcome.Ok(outcome.result)
                }
            }
        }

    /** Satu transaksi di dispatcher I/O; galat domain dibungkus `MvError.Storage`, pengecualian jadi `Unexpected`. */
    private suspend fun <T> tx(block: () -> Outcome<T, MvError>): AppResult<T> =
        guarded { withContext(dispatchers.io) { db.transactionWithResult<AppResult<T>> { block() } } }

    /** Ada playlist buatan LAIN (bukan bawaan, bukan [exceptId]) yang namanya sama menurut [playlistNameKey]? */
    private fun nameTaken(
        name: String,
        exceptId: String?,
    ): Boolean {
        val key = playlistNameKey(name)
        return rows().any { !isBuiltInPlaylistId(it.id) && it.id != exceptId && playlistNameKey(it.name) == key }
    }

    private fun rows(): List<PlaylistRow> =
        q
            .selectPlaylistRows { id, name, created, updated, source, pinned ->
                PlaylistRow(id, name, created, updated, source, pinned)
            }.executeAsList()

    private fun assemble(rows: List<PlaylistRow>): List<UserPlaylist> =
        rows.map { row ->
            UserPlaylist(
                id = row.id,
                name = row.name,
                createdAt = row.createdAt,
                updatedAt = row.updatedAt,
                tracks = q.selectUserTracks(row.id, ::trackOf).executeAsList(),
                sourceId = row.sourceId,
                pinned = row.pinned,
            )
        }

    private fun load(id: String): UserPlaylist? {
        val row =
            q
                .selectPlaylistRowById(id) { rowId, name, created, updated, source, pinned ->
                    PlaylistRow(rowId, name, created, updated, source, pinned)
                }.executeAsOneOrNull() ?: return null
        return assemble(listOf(row)).single()
    }

    /**
     * Seperti [load], tetapi "Lagu Disukai" yang belum pernah disimpan dibuat dulu (kosong). [playlists] selalu
     * menampilkannya (`ensureLiked`) sehingga bisa dipilih di sheet "Tambah ke playlist" sebelum ada barisnya di
     * database; tanpa ini menambah lagu ke sana gagal dengan `Missing` ("Playlist tidak ditemukan").
     */
    private fun loadOrLiked(id: String): UserPlaylist? {
        load(id)?.let { return it }
        if (!isBuiltInPlaylistId(id)) return null
        val now = clock.nowMs()
        val liked =
            if (id == LIKED_PODCASTS_ID) {
                UserPlaylist(LIKED_PODCASTS_ID, LIKED_PODCASTS_NAME, now, now, emptyList(), null, false)
            } else {
                UserPlaylist(LIKED_ID, LIKED_NAME, now, now, emptyList(), null, false)
            }
        insertAtFront(liked)
        return liked
    }

    /** Baris baru di DEPAN daftar (legacy: `[playlist, ...list]`), lagu pada posisi 0..n-1. */
    private fun insertAtFront(playlist: UserPlaylist) {
        q.insertPlaylist(
            playlist.id, q.minPlaylistPosition().executeAsOne() - 1, playlist.name, playlist.createdAt,
            playlist.updatedAt, playlist.sourceId, playlist.pinned,
        )
        appendTracks(playlist.id, playlist.tracks, 0)
    }

    private fun appendTracks(
        playlistId: String,
        tracks: List<Track>,
        startPosition: Int,
    ) {
        for ((offset, t) in tracks.withIndex()) {
            q.insertTrack(
                playlistId, (startPosition + offset).toLong(), t.id.value, t.title, t.artistText, t.album,
                t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
            )
        }
    }

    private fun rewriteTracks(
        playlistId: String,
        tracks: List<Track>,
    ) {
        q.deleteTracksOf(playlistId)
        appendTracks(playlistId, tracks, 0)
    }

    private fun deleteRows(playlistId: String) {
        q.deleteTracksOf(playlistId)
        q.deletePlaylist(playlistId)
    }
}
