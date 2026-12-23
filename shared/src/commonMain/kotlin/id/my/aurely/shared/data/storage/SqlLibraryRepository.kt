package id.my.aurely.shared.data.storage

import app.cash.sqldelight.coroutines.asFlow
import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.dispatch.AppDispatchers
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.StorageError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.data.stored.MAX_SAVED_PLAYLISTS
import id.my.aurely.shared.db.AurelyDb
import id.my.aurely.shared.domain.history.MAX_RECENT_PLAYS
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.library.LibrarySort
import id.my.aurely.shared.domain.library.LibraryView
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.normalizeForCollection
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.toStoredTrack
import id.my.aurely.shared.library.playlistNameKey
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

class SqlLibraryRepository(
    private val db: AurelyDb,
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
                        q.updatePlaylist(clean.url, clean.title, clean.coverUrl, clean.author, now, clean.id)
                        q.deleteTracksOf(clean.id)
                    } else {
                        val key = playlistNameKey(clean.title)
                        if (q.selectPlaylists().executeAsList().any { playlistNameKey(it.title) == key }) {
                            return@transactionWithResult Outcome.Err(MvError.Storage(StorageError.DuplicateName))
                        }
                        if (q.countPlaylists().executeAsOne() >= MAX_SAVED_PLAYLISTS) {
                            return@transactionWithResult Outcome.Err(MvError.Storage(StorageError.Limit))
                        }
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
            withContext(dispatchers.io) {
                db.transaction {
                    db.historyQueries.deleteAllRecent()
                    db.kvQueries.upsert(RECENT_CLEARED_KEY, clock.nowMs().toString())
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun mergeRecent(
        incoming: List<RecentPlay>,
        clearedAtMs: Long,
    ): AppResult<Pair<List<RecentPlay>, Long>> =
        guarded {
            withContext(dispatchers.io) {
                db.transactionWithResult<AppResult<Pair<List<RecentPlay>, Long>>> {
                    val q = db.historyQueries
                    val localCleared = db.kvQueries.selectValue(RECENT_CLEARED_KEY).executeAsOneOrNull()?.toLongOrNull() ?: 0L
                    val cut = maxOf(localCleared, clearedAtMs)
                    val local =
                        q.selectRecent { trackId, title, artist, album, dur, cover, external, isrc, playedAt, listId, listTitle ->
                            RecentPlay(trackOf(trackId, title, artist, album, dur, cover, external, isrc), playedAt, listId, listTitle)
                        }.executeAsList()
                    val merged =
                        (local + incoming)
                            .filter { it.playedAt > cut }
                            .sortedByDescending { it.playedAt }
                            .distinctBy { recentKey(it.track) }
                            .take(MAX_RECENT_PLAYS)
                    if (merged.map { recentKey(it.track) to it.playedAt } != local.map { recentKey(it.track) to it.playedAt }) {
                        q.deleteAllRecent()
                        for ((position, r) in merged.withIndex()) {
                            val t = r.track
                            q.insertRecent(
                                recentKey(t), position.toLong(), t.id.value, t.title, t.artistText, t.album,
                                t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                                r.playedAt, r.playlistId, r.playlistTitle,
                            )
                        }
                    }
                    if (cut > localCleared) db.kvQueries.upsert(RECENT_CLEARED_KEY, cut.toString())
                    Outcome.Ok(merged to cut)
                }
            }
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

private const val RECENT_CLEARED_KEY = "mv:recent-cleared-at:v1"

internal const val LIBRARY_PREFS_KEY = "aurely:library-prefs:v1"

class SqlPlayLogRepository(
    private val db: AurelyDb,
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
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun recordAll(entries: List<PlayLogEntry>): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    for (entry in entries) {
                        val t = entry.track
                        db.historyQueries.insertLog(
                            entry.at, entry.fromNativeJournal, t.id.value, t.title, t.artistText, t.album,
                            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                        )
                    }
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
