package com.musicverse.shared.data.storage

import app.cash.sqldelight.coroutines.asFlow
import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.stored.MAX_SAVED_PLAYLISTS
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.history.MAX_PLAY_LOG_ENTRIES
import com.musicverse.shared.domain.history.MAX_RECENT_PLAYS
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.library.LibraryPrefs
import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.library.LibraryView
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.normalizeForCollection
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.toStoredTrack
import com.musicverse.shared.library.playlistNameKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private data class SavedRow(
    val id: String,
    val url: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val savedAt: Long,
)

/** [LibraryRepository] di atas SQLDelight. Semua tulis = satu transaksi; semua akses di dispatcher I/O. */
class SqlLibraryRepository(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
    private val clock: Clock,
) : LibraryRepository {
    override fun savedPlaylists(): Flow<List<SavedPlaylist>> =
        db.libraryQueries
            .selectPlaylists { id, url, title, cover, author, at -> SavedRow(id, url, title, cover, author, at) }
            .asFlow()
            .map { query ->
                withContext(dispatchers.io) {
                    query.executeAsList().map { row ->
                        val tracks = db.libraryQueries.selectPlaylistTracks(row.id, ::trackOf).executeAsList()
                        SavedPlaylist(
                            playlist =
                                RemotePlaylist(
                                    id = row.id,
                                    url = row.url,
                                    title = row.title,
                                    coverUrl = row.coverUrl,
                                    author = row.author,
                                    tracks = tracks,
                                    kind = PlaylistKind.Remote,
                                    related = emptyList(),
                                ),
                            savedAt = row.savedAt,
                        )
                    }
                }
            }

    override suspend fun upsert(playlist: RemotePlaylist): AppResult<SavedPlaylist> {
        val clean = normalizeForCollection(playlist) ?: return Outcome.Err(MvError.Storage(StorageError.Invalid))
        return guarded {
            withContext(dispatchers.io) {
                db.transactionWithResult<AppResult<SavedPlaylist>> {
                    val q = db.libraryQueries
                    val now = clock.nowMs()
                    if (q.existsPlaylist(clean.id).executeAsOne() > 0L) {
                        // Id sama: diganti di tempat (posisi tetap), savedAt = sekarang (`upsertSavedPlaylist`).
                        q.updatePlaylist(clean.url, clean.title, clean.coverUrl, clean.author, now, clean.id)
                        q.deleteTracksOf(clean.id)
                    } else {
                        // Satu nama = satu playlist di Koleksi (id beda, nama sama = kembar).
                        val key = playlistNameKey(clean.title)
                        if (q.selectPlaylists().executeAsList().any { playlistNameKey(it.title) == key }) {
                            return@transactionWithResult Outcome.Err(MvError.Storage(StorageError.DuplicateName))
                        }
                        if (q.countPlaylists().executeAsOne() >= MAX_SAVED_PLAYLISTS) {
                            return@transactionWithResult Outcome.Err(MvError.Storage(StorageError.Limit))
                        }
                        // Baru: di depan daftar (posisi terkecil - 1).
                        q.insertPlaylist(
                            clean.id, q.minPlaylistPosition().executeAsOne() - 1, clean.url, clean.title,
                            clean.coverUrl, clean.author, now,
                        )
                    }
                    for ((pos, t) in clean.tracks.withIndex()) {
                        q.insertTrack(
                            clean.id, pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                        )
                    }
                    Outcome.Ok(SavedPlaylist(clean, now))
                }
            }
        }
    }

    override suspend fun remove(ids: List<String>): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    for (id in ids) {
                        db.libraryQueries.deleteTracksOf(id)
                        db.libraryQueries.deletePlaylist(id)
                    }
                }
            }
            Outcome.Ok(Unit)
        }

    override fun recent(): Flow<List<RecentPlay>> =
        db.historyQueries
            .selectRecent { trackId, title, artist, album, dur, cover, external, isrc, playedAt, listId, listTitle ->
                RecentPlay(
                    track = trackOf(trackId, title, artist, album, dur, cover, external, isrc),
                    playedAt = playedAt,
                    playlistId = listId,
                    playlistTitle = listTitle,
                )
            }.asFlow()
            .map { query -> withContext(dispatchers.io) { query.executeAsList() } }

    override suspend fun addRecent(
        track: Track,
        sourcePlaylistId: String?,
        sourcePlaylistTitle: String?,
    ): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    val q = db.historyQueries
                    val stored = toStoredTrack(track)
                    val key = recentKey(stored)
                    // Putar ulang tanpa playlist asal mewarisi playlist asal entri sebelumnya (`addRecentPlay`).
                    val previous = q.selectRecentSource(key) { id, title -> id to title }.executeAsOneOrNull()
                    val playlistId = sourcePlaylistId ?: previous?.first
                    val title = if (sourcePlaylistId != null) sourcePlaylistTitle else previous?.second
                    q.deleteRecent(key)
                    val position = q.minRecentPosition().executeAsOne() - 1
                    val storedTitle = title.takeIf { playlistId != null && !it.isNullOrEmpty() }
                    q.insertRecent(
                        key, position, stored.id.value, stored.title, stored.artistText, stored.album,
                        stored.durationSeconds?.toLong(), stored.coverUrl, stored.externalUrl, stored.isrc,
                        clock.nowMs(), playlistId, storedTitle,
                    )
                    q.trimRecent(MAX_RECENT_PLAYS.toLong())
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun clearRecent(): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) { db.historyQueries.deleteAllRecent() }
            Outcome.Ok(Unit)
        }

    override suspend fun prefs(): LibraryPrefs =
        withContext(dispatchers.io) {
            val raw = db.kvQueries.selectValue(LIBRARY_PREFS_KEY).executeAsOneOrNull()
            val obj = raw?.let { (parseJsonText(it) as? Outcome.Ok)?.value }.asObjectOrNull()
            val view = obj?.get("view").stringOrNull()
            val sort = obj?.get("sort").stringOrNull()
            LibraryPrefs(
                view = LibraryView.entries.firstOrNull { it.storedName == view } ?: LibraryView.Grid,
                sort = LibrarySort.entries.firstOrNull { it.storedName == sort } ?: LibrarySort.Recent,
            )
        }

    override suspend fun setPrefs(prefs: LibraryPrefs): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                val json = """{"version":1,"view":"${prefs.view.storedName}","sort":"${prefs.sort.storedName}"}"""
                db.kvQueries.upsert(LIBRARY_PREFS_KEY, json)
            }
            Outcome.Ok(Unit)
        }
}

/** Kunci legacy tetap dipakai supaya nilai hasil impor (`LegacyImporter`, kelas Setting) langsung terbaca. */
internal const val LIBRARY_PREFS_KEY = "musicverse:library-prefs:v1"

/** [PlayLogRepository] di atas SQLDelight. */
class SqlPlayLogRepository(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
) : PlayLogRepository {
    override fun entries(): Flow<List<PlayLogEntry>> =
        db.historyQueries
            .selectLog { at, fromNative, trackId, title, artistText, album, duration, cover, external, isrc ->
                PlayLogEntry(
                    track = trackOf(trackId, title, artistText, album, duration, cover, external, isrc),
                    at = at,
                    fromNativeJournal = fromNative,
                )
            }.asFlow()
            .map { query -> withContext(dispatchers.io) { query.executeAsList() } }

    override suspend fun record(entry: PlayLogEntry): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    val t = entry.track
                    db.historyQueries.insertLog(
                        entry.at, entry.fromNativeJournal, t.id.value, t.title, t.artistText, t.album,
                        t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                    )
                    db.historyQueries.trimLog(MAX_PLAY_LOG_ENTRIES.toLong())
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun remove(entry: PlayLogEntry): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) { db.historyQueries.deleteLogEntry(entry.at, entry.track.id.value) }
            Outcome.Ok(Unit)
        }

    override suspend fun clear(): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) { db.historyQueries.deleteAllLog() }
            Outcome.Ok(Unit)
        }
}
