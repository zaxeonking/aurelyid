package com.musicverse.shared.data.storage

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.stored.MAX_SAVED_PLAYLISTS
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.search.ARTIST_FOLLOWED_KEY
import com.musicverse.shared.search.ARTIST_FOLLOW_SEEN_KEY
import com.musicverse.shared.search.mergeFollowKeyRaw
import com.musicverse.shared.domain.history.MAX_PLAY_LOG_ENTRIES
import com.musicverse.shared.domain.history.MAX_RECENT_PLAYS
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLISTS
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.TrackDedupIndex
import com.musicverse.shared.domain.playlist.dedupeTracks
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.library.KnownPlaylist
import com.musicverse.shared.library.isDuplicateOfAny
import com.musicverse.shared.library.playlistNameKey
import com.musicverse.shared.library.songKey
import kotlinx.coroutines.withContext

/** Penanda "impor legacy sudah dijalankan" di tabel `kv` (D10-3: impor otomatis hanya sekali). */
const val LEGACY_IMPORT_MARKER_KEY = "mv2:legacy-import:v1"

/** Waktu (epoch ms) penggabungan terakhir ([LegacyImportWriter.merge]). */
const val LEGACY_MERGE_LAST_KEY = "mv2:legacy-merge:last"

/** Jumlah baris yang ditulis oleh [LegacyImportWriter.write]. */
data class LegacyImportCounts(
    val savedPlaylists: Int,
    val userPlaylists: Int,
    val recentPlays: Int,
    val playLog: Int,
    val queueTracks: Int,
    val rawKeys: Int,
)

/**
 * Jumlah yang DITAMBAHKAN oleh [LegacyImportWriter.merge] (D10-5). Yang sudah ada tidak dihitung dan tidak diubah.
 * [addedRecentPlays]/[addedPlayLog] dihitung sebelum pemangkasan batas, jadi baris yang lebih lama dari batas bisa
 * langsung terpangkas lagi. [skippedOverLimit] = entri baru yang ditolak karena batas legacy sudah penuh.
 */
data class LegacyMergeCounts(
    val addedSavedPlaylists: Int,
    val addedUserPlaylists: Int,
    val addedUserTracks: Int,
    val addedRecentPlays: Int,
    val addedPlayLog: Int,
    val addedRawKeys: Int,
    val skippedOverLimit: Int,
    /** Playlist di berkas yang DITOLAK karena kembar dengan yang sudah ada (nama sama + isi hampir sama, atau sumber Spotify sama). */
    val skippedDuplicates: Int = 0,
)

sealed interface LegacyImportWrite {
    /** Penanda sudah ada: tidak ada yang ditulis (gunakan [LegacyImportWriter.merge] untuk menambah yang baru). */
    data object AlreadyImported : LegacyImportWrite

    data class Written(
        val counts: LegacyImportCounts,
    ) : LegacyImportWrite
}

/**
 * Menulis [LegacyImportResult] ke basis data, SELALU dalam satu transaksi (gagal di tengah = tidak ada yang tersimpan).
 *
 * - [write]: impor pertama. Bila penanda [LEGACY_IMPORT_MARKER_KEY] sudah ada, tidak menulis apa pun.
 * - [merge] (D10-5, keputusan pemilik 12 Nov 2026): gabungkan berkas legacy ke data yang sudah ada TANPA duplikat dan
 *   TANPA mengubah/menghapus yang sudah ada; hanya menambah yang baru. Aturan per jenis ada di KDoc [merge].
 *
 * Batas legacy (30/100/1.000/20/1.500/500) ditegakkan pembaca Fase 8 untuk data impor, dan di sini untuk
 * penggabungan (karena gabungan bisa melampaui batas). Belum ditulis: indeks unduhan (Fase 16).
 */
class LegacyImportWriter(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
) {
    suspend fun write(
        result: LegacyImportResult,
        nowMs: Long,
    ): AppResult<LegacyImportWrite> =
        guarded {
            withContext(dispatchers.io) {
                db.transactionWithResult<Outcome<LegacyImportWrite, MvError>> {
                    if (db.kvQueries.selectValue(LEGACY_IMPORT_MARKER_KEY).executeAsOneOrNull() != null) {
                        return@transactionWithResult Outcome.Ok(LegacyImportWrite.AlreadyImported)
                    }
                    val counts = writeAll(result)
                    db.kvQueries.upsert(LEGACY_IMPORT_MARKER_KEY, nowMs.toString())
                    Outcome.Ok(LegacyImportWrite.Written(counts))
                }
            }
        }

    /**
     * Menggabungkan [result] ke data yang ada. Satu transaksi; idempoten (menggabung berkas yang sama dua kali
     * menambah 0). Identitas "sudah ada":
     *
     * - Koleksi: `id` playlist. Yang ada TIDAK disentuh (lagu di dalamnya = cuplikan dari Spotify). Baru ditambah di
     *   akhir selama < 30 playlist.
     * - Playlist saya: `id` playlist. Playlist yang ada: hanya lagu BARU ([trackIdentity]) ditambah di akhir selama
     *   < 1.000 lagu, nama/sematan/urutan tidak diubah, `updatedAt` hanya naik. Playlist baru ditambah selama < 100
     *   ("Lagu Disukai" selalu boleh).
     * - Baru diputar: `recentKey`; yang ada dilewati, lalu dipangkas ke 20 terbaru.
     * - Log putar: pasangan (`at`, ID lagu); yang ada dilewati, lalu dipangkas ke 1.500 terbaru.
     * - Pengaturan/penanda/turunan mentah: hanya kunci yang BELUM ada.
     * - Sesi dan preferensi pemutar TIDAK disentuh: itu keadaan aplikasi baru yang sedang berjalan.
     *
     * Posisi/urutan baris baru = sesudah baris yang ada **[I: urutan tampil legacy untuk Koleksi/Playlist saya
     * belum diverifikasi]**.
     */
    suspend fun merge(
        result: LegacyImportResult,
        nowMs: Long,
    ): AppResult<LegacyMergeCounts> =
        guarded {
            withContext(dispatchers.io) {
                db.transactionWithResult<Outcome<LegacyMergeCounts, MvError>> {
                    val counts = mergeAll(result)
                    db.kvQueries.upsert(LEGACY_MERGE_LAST_KEY, nowMs.toString())
                    Outcome.Ok(counts)
                }
            }
        }

    private fun writeAll(result: LegacyImportResult): LegacyImportCounts {
        // Restore bersih: nama kembar di dalam berkas digabung/dibuang dulu, supaya tidak ada dua playlist bernama sama.
        for ((index, saved) in uniqueSavedByName(result.savedPlaylists).withIndex()) insertSaved(saved, index.toLong())
        for ((index, p) in mergeSameNameUserPlaylists(result.userPlaylists).withIndex()) insertUserPlaylist(p, index.toLong())
        for ((index, r) in result.recentPlays.withIndex()) insertRecent(r, index.toLong())
        for (entry in result.playLog) insertLog(entry)

        val sessionQueries = db.sessionQueries
        val prefs = result.playerPrefs
        sessionQueries.upsertPrefs(prefs.shuffle, prefs.repeat.storedName, prefs.crossfadeSeconds.toLong())
        val session = result.session
        if (session != null) {
            sessionQueries.upsertSession(session.index.toLong(), session.shuffleOrder?.joinToString(","))
            if (session.positionSeconds > 0.0) {
                sessionQueries.upsertPosition(
                    session.queue[session.index].id.value,
                    session.positionSeconds,
                    result.sessionPositionSavedAtMs,
                )
            }
            for ((pos, t) in session.queue.withIndex()) {
                sessionQueries.insertQueueTrack(
                    pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                    t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                )
            }
        }

        var raw = 0
        for (group in listOf(result.settings, result.flags, result.derived)) {
            for ((key, value) in group) {
                // Daftar artis yang diikuti: gabung dengan yang sudah ada (jangan menimpa ikutan di aplikasi ini).
                val existing = if (key == ARTIST_FOLLOWED_KEY || key == ARTIST_FOLLOW_SEEN_KEY) db.kvQueries.selectValue(key).executeAsOneOrNull() else null
                val merged = existing?.let { mergeFollowKeyRaw(key, it, value) }
                db.kvQueries.upsert(key, merged ?: value)
                raw++
            }
        }

        return LegacyImportCounts(
            savedPlaylists = result.savedPlaylists.size,
            userPlaylists = result.userPlaylists.size,
            recentPlays = result.recentPlays.size,
            playLog = result.playLog.size,
            queueTracks = session?.queue?.size ?: 0,
            rawKeys = raw,
        )
    }

    /** Koleksi dari berkas: satu per nama ([playlistNameKey]); yang pertama dipertahankan. */
    private fun uniqueSavedByName(list: List<SavedPlaylist>): List<SavedPlaylist> {
        val seen = HashSet<String>()
        return list.filter { seen.add(playlistNameKey(it.playlist.title)) }
    }

    /**
     * Playlist buatan dari berkas: yang namanya sama ([playlistNameKey]) digabung ke yang pertama (lagu kembar dibuang,
     * maks. 1.000); bawaan ("Lagu Disukai", "Liked Podcasts") tidak disentuh selain pembuangan lagu kembar.
     */
    private fun mergeSameNameUserPlaylists(list: List<UserPlaylist>): List<UserPlaylist> {
        val out = ArrayList<UserPlaylist>()
        val byName = HashMap<String, Int>()
        for (p in list) {
            if (isBuiltInPlaylistId(p.id)) {
                out += p
                continue
            }
            val key = playlistNameKey(p.name)
            val at = byName[key]
            if (at == null) {
                byName[key] = out.size
                out += p
            } else {
                val first = out[at]
                out[at] = first.copy(tracks = first.tracks + p.tracks, updatedAt = maxOf(first.updatedAt, p.updatedAt))
            }
        }
        return out.map { it.copy(tracks = dedupeTracks(it.tracks).take(MAX_USER_PLAYLIST_TRACKS)) }
    }

    /** Semua playlist yang sudah ada (Koleksi + Playlist saya, tanpa "Lagu Disukai") sebagai pembanding anti-kembar. */
    private fun knownPlaylists(): MutableList<KnownPlaylist> {
        val known = mutableListOf<KnownPlaylist>()
        // Pemetaan lewat lambda (sama seperti SqlUserPlaylistRepository): tidak bergantung pada nama properti baris
        // buatan SQLDelight (`source_id` vs `sourceId`), penyebab galat kompilasi "Unresolved reference 'sourceId'".
        val rows = db.userPlaylistQueries.selectPlaylistRows { id, name, _, _, source, _ -> Triple(id, name, source) }.executeAsList()
        for ((id, name, source) in rows) {
            if (isBuiltInPlaylistId(id)) continue
            val keys =
                db.userPlaylistQueries.selectUserTracks(id) { _, title, artist, _, _, _, _, _ -> songKey(title, artist) }
                    .executeAsList().toHashSet()
            known += KnownPlaylist(name, keys, source)
        }
        for (row in db.libraryQueries.selectPlaylists().executeAsList()) {
            val keys =
                db.libraryQueries.selectPlaylistTracks(row.id) { _, title, artist, _, _, _, _, _ -> songKey(title, artist) }
                    .executeAsList().toHashSet()
            known += KnownPlaylist(row.title, keys, sourceId = null, aliases = setOf(row.id))
        }
        return known
    }

    private fun mergeAll(result: LegacyImportResult): LegacyMergeCounts {
        var skipped = 0
        var duplicates = 0
        val known = knownPlaylists()

        val library = db.libraryQueries
        var savedPos = library.maxPlaylistPosition().executeAsOne() + 1
        var savedTotal = library.countPlaylists().executeAsOne()
        var addedSaved = 0
        for (saved in result.savedPlaylists) {
            if (library.existsPlaylist(saved.playlist.id).executeAsOne() > 0L) continue
            val savedKeys = saved.playlist.tracks.mapTo(HashSet()) { songKey(it) }
            val savedNameKey = playlistNameKey(saved.playlist.title)
            if (known.any { playlistNameKey(it.name) == savedNameKey } ||
                isDuplicateOfAny(known, saved.playlist.title, savedKeys, saved.playlist.id)
            ) {
                duplicates++
                continue
            }
            if (savedTotal >= MAX_SAVED_PLAYLISTS) {
                skipped++
                continue
            }
            insertSaved(saved, savedPos)
            known += KnownPlaylist(saved.playlist.title, savedKeys, sourceId = null, aliases = setOf(saved.playlist.id))
            savedPos++
            savedTotal++
            addedSaved++
        }

        val mine = db.userPlaylistQueries
        var userPos = mine.maxPlaylistPosition().executeAsOne() + 1
        var userTotal = mine.countPlaylists().executeAsOne()
        var addedUserPlaylists = 0
        var addedUserTracks = 0
        // Menggabungkan [tracks] ke playlist [targetId] yang sudah ada: hanya lagu BARU (aturan [TrackDedupIndex]: id sama,
        // atau judul+artis sama dengan durasi berdekatan) yang ditambah di akhir; nilai = jumlah yang masuk.
        fun mergeTracksInto(
            targetId: String,
            tracks: List<Track>,
            updatedAt: Long,
        ): Int {
            val index =
                TrackDedupIndex(
                    mine.selectUserTracks(targetId) { trackId, title, artist, album, duration, cover, url, isrc ->
                        Track(TrackId(trackId), title, artist, album, duration?.toInt(), cover, url, isrc)
                    }.executeAsList(),
                )
            var trackPos = mine.maxTrackPosition(targetId).executeAsOne() + 1
            var added = 0
            for (t in tracks) {
                if (!index.add(t)) continue
                if (trackPos >= MAX_USER_PLAYLIST_TRACKS) {
                    skipped++
                    continue
                }
                insertUserTrack(targetId, trackPos, t)
                trackPos++
                added++
            }
            if (added > 0) mine.touchPlaylist(updatedAt, targetId)
            return added
        }

        for (p in result.userPlaylists) {
            if (mine.existsPlaylist(p.id).executeAsOne() > 0L) {
                addedUserTracks += mergeTracksInto(p.id, p.tracks, p.updatedAt)
                continue
            }
            if (!isBuiltInPlaylistId(p.id)) {
                // Playlist BERNAMA SAMA sudah ada (id beda): lagunya digabung ke sana, tidak dibuat playlist kembar.
                val nameKey = playlistNameKey(p.name)
                val sameName =
                    mine.selectPlaylistRows { id, name, _, _, _, _ -> id to name }.executeAsList()
                        .firstOrNull { (id, name) -> !isBuiltInPlaylistId(id) && playlistNameKey(name) == nameKey }
                if (sameName != null) {
                    addedUserTracks += mergeTracksInto(sameName.first, p.tracks, p.updatedAt)
                    duplicates++
                    continue
                }
            }
            val unique = dedupeTracks(p.tracks)
            val keys = unique.mapTo(HashSet()) { songKey(it) }
            if (!isBuiltInPlaylistId(p.id) && isDuplicateOfAny(known, p.name, keys, p.sourceId)) {
                duplicates++
                continue
            }
            if (!isBuiltInPlaylistId(p.id) && userTotal >= MAX_USER_PLAYLISTS) {
                skipped++
                continue
            }
            insertUserPlaylist(p.copy(tracks = unique), userPos)
            if (!isBuiltInPlaylistId(p.id)) known += KnownPlaylist(p.name, keys, p.sourceId)
            userPos++
            userTotal++
            addedUserPlaylists++
            addedUserTracks += unique.size
        }

        val history = db.historyQueries
        var recentPos = history.maxRecentPosition().executeAsOne() + 1
        var addedRecent = 0
        for (r in result.recentPlays) {
            if (history.existsRecent(recentKey(r.track)).executeAsOne() > 0L) continue
            insertRecent(r, recentPos)
            recentPos++
            addedRecent++
        }
        if (addedRecent > 0) history.trimRecent(MAX_RECENT_PLAYS.toLong())

        var addedLog = 0
        for (entry in result.playLog) {
            if (history.existsLog(entry.at, entry.track.id.value).executeAsOne() > 0L) continue
            insertLog(entry)
            addedLog++
        }
        if (addedLog > 0) history.trimLog(MAX_PLAY_LOG_ENTRIES.toLong())

        var addedRaw = 0
        for (group in listOf(result.settings, result.flags, result.derived)) {
            for ((key, value) in group) {
                val existing = db.kvQueries.selectValue(key).executeAsOneOrNull()
                if (existing != null) {
                    // Hanya dua kunci artis yang digabung isinya; kunci lain tetap "yang sudah ada menang".
                    val merged = mergeFollowKeyRaw(key, existing, value) ?: continue
                    if (merged == existing) continue
                    db.kvQueries.upsert(key, merged)
                    addedRaw++
                    continue
                }
                db.kvQueries.upsert(key, value)
                addedRaw++
            }
        }

        return LegacyMergeCounts(
            addedSavedPlaylists = addedSaved,
            addedUserPlaylists = addedUserPlaylists,
            addedUserTracks = addedUserTracks,
            addedRecentPlays = addedRecent,
            addedPlayLog = addedLog,
            addedRawKeys = addedRaw,
            skippedOverLimit = skipped,
            skippedDuplicates = duplicates,
        )
    }

    private fun insertSaved(
        saved: SavedPlaylist,
        position: Long,
    ) {
        val list = saved.playlist
        db.libraryQueries.insertPlaylist(
            list.id, position, list.url, list.title, list.coverUrl, list.author, saved.savedAt,
        )
        for ((pos, t) in list.tracks.withIndex()) {
            db.libraryQueries.insertTrack(
                list.id, pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
            )
        }
    }

    private fun insertUserPlaylist(
        p: UserPlaylist,
        position: Long,
    ) {
        db.userPlaylistQueries.insertPlaylist(p.id, position, p.name, p.createdAt, p.updatedAt, p.sourceId, p.pinned)
        for ((pos, t) in p.tracks.withIndex()) insertUserTrack(p.id, pos.toLong(), t)
    }

    private fun insertUserTrack(
        playlistId: String,
        position: Long,
        t: Track,
    ) {
        db.userPlaylistQueries.insertTrack(
            playlistId, position, t.id.value, t.title, t.artistText, t.album,
            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
        )
    }

    private fun insertRecent(
        r: RecentPlay,
        position: Long,
    ) {
        val t = r.track
        db.historyQueries.insertRecent(
            recentKey(t), position, t.id.value, t.title, t.artistText, t.album,
            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
            r.playedAt, r.playlistId, r.playlistTitle,
        )
    }

    private fun insertLog(entry: PlayLogEntry) {
        val t = entry.track
        db.historyQueries.insertLog(
            entry.at, entry.fromNativeJournal, t.id.value, t.title, t.artistText, t.album,
            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
        )
    }
}
