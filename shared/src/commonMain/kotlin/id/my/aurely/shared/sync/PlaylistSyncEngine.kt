package id.my.aurely.shared.sync

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.AppleKind
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.domain.track.parseAppleMusicLink

interface SyncLocalStore {
    suspend fun playlist(localId: String): UserPlaylist?

    suspend fun createPlaylist(name: String): AppResult<String>

    suspend fun addTracks(
        localId: String,
        tracks: List<Track>,
    ): AppResult<Unit>

    suspend fun addTracksCounted(
        localId: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> = addTracks(localId, tracks).map { BulkAddResult(tracks.size, 0) }

    suspend fun removeTracks(
        localId: String,
        trackIds: List<String>,
    ): AppResult<Int> = Outcome.Err(MvError.BadResponse("sync_remove_unsupported"))
}

interface SyncLinkStore {
    suspend fun links(): List<SyncLink>

    suspend fun link(
        localId: String,
        provider: SyncProvider,
    ): SyncLink?

    suspend fun save(link: SyncLink)

    suspend fun delete(
        localId: String,
        provider: SyncProvider,
    )
}

data class SyncReport(
    val addedToLocal: Int,
    val addedToRemote: Int,
    val unmatched: Int,
    val skipped: List<SkippedTrack> = emptyList(),
)

class PlaylistSyncEngine(
    private val local: SyncLocalStore,
    private val links: SyncLinkStore,
    private val clock: Clock,
) {
    suspend fun linkExisting(
        localId: String,
        remote: RemoteLibraryProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> =
        sync(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)

    suspend fun importRemote(
        remote: RemoteLibraryProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> {
        val localId =
            when (val created = local.createPlaylist(ref.name)) {
                is Outcome.Ok -> created.value
                is Outcome.Err -> return created
            }
        return syncNewLink(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)
    }

    suspend fun exportLocal(
        localId: String,
        remote: RemoteLibraryProvider,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> {
        val playlist = local.playlist(localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val ref =
            when (val created = remote.createPlaylist(playlist.name)) {
                is Outcome.Ok -> created.value
                is Outcome.Err -> return created
            }
        return syncNewLink(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)
    }

    private suspend fun syncNewLink(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<SyncReport> {
        links.save(link)
        return sync(link, remote)
    }

    suspend fun sync(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<SyncReport> {
        val playlist = local.playlist(link.localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val remoteTracks =
            when (val fetched = remote.playlistTracks(link.remoteId)) {
                is Outcome.Ok -> fetched.value
                is Outcome.Err -> return fetched
            }
        val dropped = remote.lastDroppedRows
        val plan = planPlaylistSync(playlist.tracks, remoteTracks, link.baseKeys, link.direction)
        val skipped = ArrayList<SkippedTrack>(plan.skipped)
        repeat(dropped) { skipped += SkippedTrack("", "", SkipReason.Unreadable) }

        var addedLocal = 0
        if (plan.addToLocal.isNotEmpty()) {
            when (val added = local.addTracksCounted(link.localId, plan.addToLocal.map { it.track })) {
                is Outcome.Err -> return added
                is Outcome.Ok -> {
                    addedLocal = added.value.added
                    for (item in added.value.items) {
                        skipped += skippedOf(item.track, if (item.overLimit) SkipReason.PlaylistFull else SkipReason.AlreadyInPlaylist)
                    }
                }
            }
        }

        val ids = ArrayList<String>()
        val chosen = HashSet<String>()
        val unmatchedIds = HashSet<String>()
        var unmatched = 0
        var searchOk = 0
        var searchError: MvError? = null
        for (track in plan.addToRemote) {
            var id = directIdOf(remote.provider, track)
            var why = SkipReason.NoSearchResult
            if (id == null) {
                when (val found = remote.searchCandidates(track)) {
                    is Outcome.Ok -> {
                        searchOk++
                        id = TrackMatcher.best(track, found.value)?.providerId
                        if (id == null && found.value.isNotEmpty()) why = SkipReason.LowMatch
                    }
                    is Outcome.Err -> {
                        if (searchError == null) searchError = found.error
                        why = SkipReason.SearchFailed
                    }
                }
            }
            val resolved = id
            if (resolved == null) {
                unmatched++
                unmatchedIds += TrackMatcher.ids(track)
                skipped += skippedOf(track, why)
            } else if (chosen.add(resolved)) {
                ids += resolved
            } else {
                skipped += skippedOf(track, SkipReason.DuplicateInList)
            }
        }
        val failedSearch = searchError
        if (ids.isEmpty() && unmatched > 0 && searchOk == 0 && failedSearch != null) return Outcome.Err(failedSearch)
        if (ids.isNotEmpty()) {
            val pushed = remote.addTracks(link.remoteId, ids.distinct())
            if (pushed is Outcome.Err) return pushed
        }

        links.save(
            link.copy(
                baseKeys = plan.nextBase - unmatchedIds,
                lastSyncedAt = clock.nowMs(),
            ),
        )
        return Outcome.Ok(SyncReport(addedLocal, ids.distinct().size, unmatched, skipped))
    }

    suspend fun staleImports(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<List<Track>> {
        val playlist = local.playlist(link.localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val remoteTracks =
            when (val fetched = remote.playlistTracks(link.remoteId)) {
                is Outcome.Ok -> fetched.value
                is Outcome.Err -> return fetched
            }
        return Outcome.Ok(staleRemoteImports(playlist.tracks, remoteTracks))
    }

    suspend fun removeStaleImports(
        link: SyncLink,
        remote: RemoteLibraryProvider,
        trackIds: Set<String>,
    ): AppResult<Int> {
        val candidates =
            when (val r = staleImports(link, remote)) {
                is Outcome.Ok -> r.value.filter { it.id.value in trackIds }
                is Outcome.Err -> return r
            }
        if (candidates.isEmpty()) return Outcome.Ok(0)
        val removed =
            when (val r = local.removeTracks(link.localId, candidates.map { it.id.value })) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val dropped = HashSet<String>()
        for (track in candidates) dropped += TrackMatcher.ids(track)
        links.save(link.copy(baseKeys = link.baseKeys - dropped))
        return Outcome.Ok(removed)
    }
}

internal fun directIdOf(
    provider: SyncProvider,
    track: Track,
): String? {
    val url = track.externalUrl ?: return null
    return when (provider) {
        SyncProvider.Spotify -> extractSpotifyTrackId(url)
        SyncProvider.YoutubeMusic -> youtubeVideoIdOf(url)
        SyncProvider.AppleMusic -> appleSongIdOf(url)
    }
}

internal fun appleSongIdOf(url: String): String? =
    parseAppleMusicLink(url)?.takeIf { it.kind == AppleKind.Song }?.id?.takeIf { id -> id.isNotEmpty() && id.all { it.isDigit() } }

internal fun youtubeVideoIdOf(url: String): String? {
    if (!url.contains("youtube.com/watch") && !url.contains("youtu.be/")) return null
    val fromQuery = Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
    return fromQuery ?: Regex("""youtu\.be/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
}
