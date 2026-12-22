package id.my.aurely.shared.sync

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.StorageError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.playlist.LIKED_ID as MY_LIKED_ID
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.isSamePlaylist
import id.my.aurely.shared.library.playlistNameKey
import id.my.aurely.shared.search.remoteArtistId
import id.my.aurely.shared.sync.remote.CoverFallbackResolver
import id.my.aurely.shared.sync.remote.LIKED_ID as SPOTIFY_LIKED_ID
import id.my.aurely.shared.sync.remote.SpotifyEmbedCovers
import id.my.aurely.shared.sync.remote.fillTrackCovers
import id.my.aurely.shared.sync.remote.isSpotifyArtistId
import id.my.aurely.shared.sync.remote.spotifyRawId
import id.my.aurely.shared.sync.remote.isSpotifyPlaylistId
import id.my.aurely.shared.sync.remote.tidyCoverUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface RemoteImportResult {
    data class Added(
        val localId: String,
        val added: Int,
        val skipped: Int,
        val skippedTracks: List<SkippedTrack> = emptyList(),
    ) : RemoteImportResult

    data class Synced(
        val localId: String,
        val added: Int,
        val skippedTracks: List<SkippedTrack> = emptyList(),
    ) : RemoteImportResult

    data object AlreadyInLibrary : RemoteImportResult

    data object LibraryFull : RemoteImportResult

    data object NeedsLogin : RemoteImportResult

    data object Network : RemoteImportResult

    data object Failed : RemoteImportResult
}

class RemoteLibraryImporter(
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val playlists: UserPlaylistRepository,
    private val library: LibraryRepository,
    private val embedCovers: SpotifyEmbedCovers? = null,
    private val coverFallback: CoverFallbackResolver? = null,
    private val episodeResolver: PodcastEpisodeResolver? = null,
) {
    private suspend fun playable(tracks: List<RemoteTrack>): List<Track> =
        tracks.map { it.track }.let { list -> episodeResolver?.resolveAll(list) ?: list }

    suspend fun signedIn(provider: SyncProvider): Boolean = isSignedIn(provider)

    fun lastError(provider: SyncProvider): String? = providers[provider]?.lastErrorDetail

    suspend fun list(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val result = remote.listPlaylists().toLink()
        return if (result is LinkResult.Ok) LinkResult.Ok(enrichListCovers(provider, result.value)) else result
    }

    fun canAutoAdd(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean = !isSpotifyLiked(provider, ref) && !(provider == SyncProvider.Spotify && isSpotifyArtistId(ref.id))

    fun canCount(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        ref.trackCount == null &&
            !(provider == SyncProvider.Spotify && (ref.id == SPOTIFY_LIKED_ID || !isSpotifyPlaylistId(ref.id)))

    suspend fun trackCount(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Int? {
        val remote = providers[provider] ?: return null
        if (!isSignedIn(provider)) return null
        return (remote.playlistTracks(ref.id) as? Outcome.Ok)?.value?.size
    }

    fun supportsAlbums(provider: SyncProvider): Boolean = providers[provider]?.supportsAlbums == true

    suspend fun listAlbums(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listAlbums().toLink()
    }

    fun supportsArtists(provider: SyncProvider): Boolean = providers[provider]?.supportsArtists == true

    fun supportsPodcasts(provider: SyncProvider): Boolean = providers[provider]?.supportsPodcasts == true

    suspend fun listArtists(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listArtists().toLink()
    }

    suspend fun followableArtists(provider: SyncProvider): LinkResult<List<Artist>> =
        when (val r = listArtists(provider)) {
            is LinkResult.Ok ->
                LinkResult.Ok(
                    r.value
                        .filter { it.name.isNotBlank() }
                        .map { ref -> followableArtist(provider, ref) },
                )
            LinkResult.NeedsLogin -> LinkResult.NeedsLogin
            LinkResult.Network -> LinkResult.Network
            LinkResult.Cancelled -> LinkResult.Cancelled
            else -> LinkResult.Failed
        }

    fun followableArtist(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Artist = Artist(remoteArtistId(provider.key, spotifyRawId(ref.id)), ref.name, ref.coverUrl, 0L)

    suspend fun listPodcasts(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return remote.listPodcasts().toLink()
    }

    suspend fun tracks(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): LinkResult<List<RemoteTrack>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val result = remote.playlistTracks(ref.id).toLink()
        return if (result is LinkResult.Ok && provider == SyncProvider.Spotify) {
            LinkResult.Ok(enrichTrackCovers(ref, result.value))
        } else {
            result
        }
    }

    private suspend fun enrichTrackCovers(
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): List<RemoteTrack> {
        if (tracks.none { it.track.coverUrl.isNullOrBlank() }) return tracks
        val embed = if (ref.id != SPOTIFY_LIKED_ID && isSpotifyPlaylistId(ref.id)) embedCovers?.playlist(ref.id) else null
        return fillTrackCovers(tracks, embed, coverFallback)
    }

    private suspend fun enrichListCovers(
        provider: SyncProvider,
        refs: List<RemotePlaylistRef>,
    ): List<RemotePlaylistRef> {
        val embed = embedCovers
        if (provider != SyncProvider.Spotify || embed == null) return refs
        val need = refs.filter { it.coverUrl.isNullOrBlank() && it.id != SPOTIFY_LIKED_ID }.take(MAX_LIST_ENRICH)
        if (need.isEmpty()) return refs
        val gate = Semaphore(4)
        val found =
            coroutineScope {
                need.map { r -> async { gate.withPermit { r.id to embed.playlist(r.id)?.playlistCover } } }.awaitAll()
            }.toMap()
        return refs.map { r ->
            val cover = found[r.id]?.takeIf { it.isNotBlank() }
            if (cover == null) r else r.copy(coverUrl = tidyCoverUrl(cover))
        }
    }

    suspend fun isInLibrary(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        !isSpotifyLiked(provider, ref) &&
            (existing(provider, ref) != null || sameNameMine(ref) != null || inCollection(provider, ref))

    suspend fun savedRefIds(
        provider: SyncProvider,
        refs: List<RemotePlaylistRef>,
    ): Set<String> {
        val mine = playlists.playlists().first().filter { !isBuiltInPlaylistId(it.id) }
        val saved = library.savedPlaylists().first()
        val sources = mine.mapNotNullTo(HashSet()) { it.sourceId } + saved.map { it.playlist.id }
        val names = mine.mapTo(HashSet()) { playlistNameKey(it.name) } + saved.map { playlistNameKey(it.playlist.title) }
        val out = HashSet<String>()
        for (ref in refs) {
            if (isSpotifyLiked(provider, ref)) continue
            val sid = sourceIdFor(provider, ref)
            if ((sid != null && sid in sources) || playlistNameKey(ref.name) in names) out += ref.id
        }
        return out
    }

    private suspend fun sameNameMine(ref: RemotePlaylistRef): UserPlaylist? =
        playlists.playlists().first().firstOrNull { !isBuiltInPlaylistId(it.id) && playlistNameKey(it.name) == playlistNameKey(ref.name) }

    suspend fun addToLibrary(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): RemoteImportResult {
        if (!isSignedIn(provider)) return RemoteImportResult.NeedsLogin
        if (isSpotifyLiked(provider, ref)) {
            return when (val r = playlists.addTracks(MY_LIKED_ID, tracks.map { it.track })) {
                is Outcome.Ok -> RemoteImportResult.Added(MY_LIKED_ID, r.value.added, r.value.skipped, r.value.toSkippedTracks())
                is Outcome.Err -> RemoteImportResult.Failed
            }
        }
        if (existing(provider, ref) != null) return RemoteImportResult.AlreadyInLibrary
        val sameName = sameNameMine(ref)
        if (sameName != null) {
            return when (val r = playlists.addTracks(sameName.id, playable(tracks))) {
                is Outcome.Ok -> RemoteImportResult.Synced(sameName.id, r.value.added, r.value.toSkippedTracks())
                is Outcome.Err -> RemoteImportResult.Failed
            }
        }
        if (twinInCollection(ref, tracks.map { it.track })) return RemoteImportResult.AlreadyInLibrary
        val sourceId = sourceIdFor(provider, ref)
        val created =
            when (val r = playlists.create(ref.name, sourceId)) {
                is Outcome.Ok -> r.value
                is Outcome.Err ->
                    return if (r.error == MvError.Storage(StorageError.Limit)) RemoteImportResult.LibraryFull else RemoteImportResult.Failed
            }
        return when (val r = playlists.addTracks(created.id, playable(tracks))) {
            is Outcome.Ok -> RemoteImportResult.Added(created.id, r.value.added, r.value.skipped, r.value.toSkippedTracks())
            is Outcome.Err -> RemoteImportResult.Failed
        }
    }

    suspend fun syncExisting(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        tracks: List<RemoteTrack>,
    ): RemoteImportResult {
        if (!isSignedIn(provider)) return RemoteImportResult.NeedsLogin
        if (isSpotifyLiked(provider, ref)) return addToLibrary(provider, ref, tracks)
        val target =
            existing(provider, ref)
                ?: sameNameMine(ref)
                ?: if (inCollection(provider, ref)) {
                    when (val r = playlists.create(ref.name, ref.id)) {
                        is Outcome.Ok -> r.value
                        is Outcome.Err ->
                            return if (r.error == MvError.Storage(StorageError.Limit)) RemoteImportResult.LibraryFull else RemoteImportResult.Failed
                    }
                } else {
                    return RemoteImportResult.Failed
                }
        return when (val r = playlists.addTracks(target.id, playable(tracks))) {
            is Outcome.Ok -> RemoteImportResult.Synced(target.id, r.value.added, r.value.toSkippedTracks())
            is Outcome.Err -> RemoteImportResult.Failed
        }
    }

    private fun isSpotifyLiked(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean = provider == SyncProvider.Spotify && ref.id == SPOTIFY_LIKED_ID

    private fun sourceIdFor(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): String? = if (provider == SyncProvider.Spotify && isSpotifyPlaylistId(ref.id)) ref.id else null

    private suspend fun existing(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): UserPlaylist? {
        val key = sourceIdFor(provider, ref)
        return playlists.playlists().first().firstOrNull {
            if (isBuiltInPlaylistId(it.id)) return@firstOrNull false
            if (key != null) it.sourceId == key else it.sourceId == null && it.name == ref.name
        }
    }

    private suspend fun twinInCollection(
        ref: RemotePlaylistRef,
        tracks: List<Track>,
    ): Boolean = library.savedPlaylists().first().any { isSamePlaylist(it.playlist.title, it.playlist.tracks, ref.name, tracks) }

    private suspend fun inCollection(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ): Boolean =
        provider == SyncProvider.Spotify && isSpotifyPlaylistId(ref.id) && library.savedPlaylists().first().any { it.playlist.id == ref.id }
}

private const val MAX_LIST_ENRICH = 12

private fun <T> id.my.aurely.shared.core.result.AppResult<T>.toLink(): LinkResult<T> =
    when (this) {
        is Outcome.Ok -> LinkResult.Ok(value)
        is Outcome.Err ->
            when {
                error.isAuthFailure() -> LinkResult.NeedsLogin
                error is MvError.Network -> LinkResult.Network
                error == MvError.Cancelled -> LinkResult.Cancelled
                else -> LinkResult.Failed
            }
    }
