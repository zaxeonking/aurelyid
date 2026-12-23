package id.my.aurely.shared.domain.repository

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.SavedDownloadQueue
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.player.PlayerPrefs
import id.my.aurely.shared.domain.player.SavedSession
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.TransferResult
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import id.my.aurely.shared.domain.playlist.UserPlaylistSummary
import id.my.aurely.shared.domain.playlist.toSummary

interface LibraryRepository {
    fun savedPlaylists(): Flow<List<SavedPlaylist>>

    suspend fun upsert(playlist: RemotePlaylist): AppResult<SavedPlaylist>

    suspend fun remove(ids: List<String>): AppResult<Unit>

    fun recent(): Flow<List<RecentPlay>>

    suspend fun addRecent(
        track: Track,
        sourcePlaylistId: String?,
        sourcePlaylistTitle: String?,
    ): AppResult<Unit>

    suspend fun clearRecent(): AppResult<Unit>

    /** Gabungkan riwayat dari akun. Yang diputar sebelum `clearedAtMs` dibuang. */
    suspend fun mergeRecent(
        incoming: List<RecentPlay>,
        clearedAtMs: Long,
    ): AppResult<Pair<List<RecentPlay>, Long>> = Outcome.Ok(incoming to clearedAtMs)

    suspend fun prefs(): LibraryPrefs

    suspend fun setPrefs(prefs: LibraryPrefs): AppResult<Unit>
}

interface PlayLogRepository {
    fun entries(): Flow<List<PlayLogEntry>>

    suspend fun record(entry: PlayLogEntry): AppResult<Unit>

    suspend fun recordAll(entries: List<PlayLogEntry>): AppResult<Unit> {
        for (e in entries) {
            when (val r = record(e)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }
        return Outcome.Ok(Unit)
    }

    suspend fun remove(entry: PlayLogEntry): AppResult<Unit>

    suspend fun clear(): AppResult<Unit>
}

interface UserPlaylistRepository {
    fun playlists(): Flow<List<UserPlaylist>>

    val playlistsShared: Flow<List<UserPlaylist>> get() = playlists()

    val playlistSummaries: Flow<List<UserPlaylistSummary>> get() = playlistsShared.map { list -> list.map { it.toSummary() } }

    val likedIdentities: Flow<Set<String>>
        get() =
            playlistsShared.map { list ->
                list
                    .filter { id.my.aurely.shared.domain.playlist.isLikedPlaylistId(it.id) }
                    .flatMap { it.tracks }
                    .mapTo(HashSet()) { id.my.aurely.shared.domain.playlist.trackIdentity(it) }
            }

    fun playlist(id: String): Flow<UserPlaylist?> = playlistsShared.map { list -> list.firstOrNull { it.id == id } }

    suspend fun playlistTracks(id: String): List<Track> = playlists().first().firstOrNull { it.id == id }?.tracks.orEmpty()

    suspend fun create(
        name: String,
        sourceId: String? = null,
    ): AppResult<UserPlaylist>

    suspend fun rename(
        id: String,
        name: String,
    ): AppResult<UserPlaylist>

    suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ): AppResult<UserPlaylist>

    suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>>

    suspend fun restore(playlist: UserPlaylist): AppResult<UserPlaylist>

    suspend fun toggleLike(track: Track): AppResult<Boolean>

    suspend fun episodeIdentities(): Set<String> = emptySet()

    suspend fun isPodcastLike(track: Track): Boolean = isPodcastEpisodeTrack(track)

    suspend fun markEpisodes(tracks: List<Track>): AppResult<Unit> = Outcome.Ok(Unit)

    suspend fun moveLikedEpisodes(): AppResult<Int> = Outcome.Ok(0)

    suspend fun restoreEpisodeIds(podcastPlaylistIds: Set<String>): AppResult<Int> = Outcome.Ok(0)

    suspend fun addTrack(
        id: String,
        track: Track,
    ): AppResult<Unit>

    suspend fun addTracks(
        id: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult>

    suspend fun fillMissingCovers(
        id: String,
        covers: Map<String, String>,
    ): AppResult<Int> = Outcome.Ok(0)

    suspend fun removeTracks(
        id: String,
        trackIds: List<String>,
    ): AppResult<Int>

    suspend fun moveTrack(
        id: String,
        from: Int,
        to: Int,
    ): AppResult<Unit>

    suspend fun transfer(
        fromId: String,
        toId: String,
        trackIds: List<String>?,
        mode: TransferMode,
    ): AppResult<TransferResult>
}

interface PlayerSessionRepository {
    suspend fun save(
        queue: List<Track>,
        index: Int,
        shuffleOrder: List<Int>?,
    ): AppResult<Unit>

    suspend fun savePosition(
        trackId: String,
        seconds: Double,
    ): AppResult<Unit>

    suspend fun load(): SavedSession?

    suspend fun savedPositionAt(): Long

    suspend fun clear(): AppResult<Unit>

    suspend fun prefs(): PlayerPrefs

    suspend fun setPrefs(prefs: PlayerPrefs): AppResult<Unit>
}

interface DownloadRepository {
    fun downloads(): Flow<List<Download>>

    suspend fun downloadedKeys(): Set<String>

    suspend fun saveDownload(download: Download): AppResult<Unit>

    suspend fun removeDownloads(keys: Set<String>): AppResult<List<Download>>

    suspend fun replaceDownloads(downloads: List<Download>): AppResult<Unit>

    suspend fun addMissingDownloads(downloads: List<Download>): AppResult<Int>

    suspend fun loadQueue(): SavedDownloadQueue

    suspend fun saveQueue(saved: SavedDownloadQueue): AppResult<Unit>

    suspend fun settings(): DownloadSettings

    suspend fun setSettings(settings: DownloadSettings): AppResult<Unit>
}
