package id.my.aurely.shared.sync

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.track.Track

enum class SyncProvider(
    val key: String,
) {
    Spotify("spotify"),
    YoutubeMusic("ytmusic"),
    AppleMusic("applemusic"),
    ;

    companion object {
        fun fromKey(key: String): SyncProvider? = entries.firstOrNull { it.key == key }
    }
}

enum class SkipReason {
    PlaylistFull,

    SearchFailed,

    NoSearchResult,

    LowMatch,

    RemovedHere,

    RemovedThere,

    DuplicateInList,

    AlreadyInPlaylist,

    NoTitle,

    Unreadable,
}

data class SkippedTrack(
    val title: String,
    val artist: String,
    val reason: SkipReason,
)

fun skippedOf(
    track: Track,
    reason: SkipReason,
): SkippedTrack = SkippedTrack(track.title.trim(), track.artistText.trim(), reason)

fun BulkAddResult.toSkippedTracks(): List<SkippedTrack> =
    items.map { skippedOf(it.track, if (it.overLimit) SkipReason.PlaylistFull else SkipReason.AlreadyInPlaylist) }

fun List<SkippedTrack>.groupedByReason(): List<Pair<SkipReason, List<SkippedTrack>>> =
    SkipReason.entries.mapNotNull { reason -> filter { it.reason == reason }.takeIf { it.isNotEmpty() }?.let { reason to it } }

enum class SyncDirection {
    TwoWay,
    PullOnly,
    PushOnly,
}

data class RemotePlaylistRef(
    val id: String,
    val name: String,
    val trackCount: Int?,
    val coverUrl: String? = null,
)

data class RemoteTrack(
    val providerId: String,
    val track: Track,
)

data class SyncLink(
    val localId: String,
    val provider: SyncProvider,
    val remoteId: String,
    val remoteName: String,
    val direction: SyncDirection,
    val baseKeys: Set<String>,
    val lastSyncedAt: Long,
)

interface RemoteLibraryProvider {
    val provider: SyncProvider

    val lastErrorDetail: String? get() = null

    suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>>

    val supportsAlbums: Boolean get() = false

    suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    val supportsArtists: Boolean get() = false

    suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    val supportsPodcasts: Boolean get() = false

    suspend fun listPodcasts(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    val lastDroppedRows: Int get() = 0

    suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>>

    suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef>

    suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit>

    suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>>
}
