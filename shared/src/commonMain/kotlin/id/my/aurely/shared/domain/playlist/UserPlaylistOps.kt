package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.core.error.StorageError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.domain.track.toStoredTrack

data class BulkSkip(
    val track: Track,
    val overLimit: Boolean,
)

data class BulkAddResult(
    val added: Int,
    val skipped: Int,
    val items: List<BulkSkip> = emptyList(),
) {
    val overLimit: Int get() = items.count { it.overLimit }
}

enum class TransferMode { Copy, Move }

data class TransferResult(
    val added: Int,
    val duplicates: Int,
    val kept: Int,
)

data class TransferOutcome(
    val from: UserPlaylist,
    val to: UserPlaylist,
    val result: TransferResult,
)

private fun copyForPlaylist(
    track: Track,
    newId: () -> String,
): Track {
    if (isPodcastEpisodeTrack(track)) return toStoredTrack(track)
    val spotifyId = track.externalUrl?.let { extractSpotifyTrackId(it) } ?: "track"
    return toStoredTrack(track).copy(id = TrackId("${newId()}-$spotifyId"))
}

fun renameUserPlaylist(
    playlist: UserPlaylist,
    rawName: String,
    now: Long,
): Outcome<UserPlaylist, StorageError> {
    if (isBuiltInPlaylistId(playlist.id)) return Outcome.Err(StorageError.Protected)
    val name = cleanPlaylistName(rawName) ?: return Outcome.Err(StorageError.Invalid)
    return Outcome.Ok(playlist.copy(name = name, updatedAt = now))
}

fun pinUserPlaylist(
    playlist: UserPlaylist,
    pinned: Boolean,
): Outcome<UserPlaylist, StorageError> {
    if (isBuiltInPlaylistId(playlist.id)) return Outcome.Err(StorageError.Protected)
    return Outcome.Ok(playlist.copy(pinned = pinned))
}

fun addTrackToUserPlaylist(
    playlist: UserPlaylist,
    track: Track,
    now: Long,
    newId: () -> String,
): Outcome<UserPlaylist, StorageError> {
    if (TrackDedupIndex(playlist.tracks).contains(track)) return Outcome.Err(StorageError.Duplicate)
    if (playlist.tracks.size >= MAX_USER_PLAYLIST_TRACKS) return Outcome.Err(StorageError.Limit)
    return Outcome.Ok(playlist.copy(tracks = playlist.tracks + copyForPlaylist(track, newId), updatedAt = now))
}

fun addTracksToUserPlaylist(
    playlist: UserPlaylist,
    tracks: List<Track>,
    now: Long,
    newId: () -> String,
): Pair<UserPlaylist, BulkAddResult> {
    val index = TrackDedupIndex(playlist.tracks)
    val next = ArrayList(playlist.tracks)
    var added = 0
    var skipped = 0
    val skippedItems = ArrayList<BulkSkip>()
    for (track in tracks) {
        val full = next.size >= MAX_USER_PLAYLIST_TRACKS
        if (full || !index.add(track)) {
            skipped++
            skippedItems += BulkSkip(track, overLimit = full)
            continue
        }
        next.add(copyForPlaylist(track, newId))
        added++
    }
    val result = BulkAddResult(added, skipped, skippedItems)
    return if (added == 0) playlist to result else playlist.copy(tracks = next, updatedAt = now) to result
}

fun removeTracksFromUserPlaylist(
    playlist: UserPlaylist,
    trackIds: Set<String>,
    now: Long,
): Outcome<Pair<UserPlaylist, Int>, StorageError> {
    val kept = playlist.tracks.filter { it.id.value !in trackIds }
    val removed = playlist.tracks.size - kept.size
    if (removed == 0) return Outcome.Err(StorageError.Missing)
    return Outcome.Ok(playlist.copy(tracks = kept, updatedAt = now) to removed)
}

fun moveTrackInUserPlaylist(
    playlist: UserPlaylist,
    from: Int,
    to: Int,
    now: Long,
): Outcome<UserPlaylist, StorageError> {
    val max = playlist.tracks.size - 1
    if (from < 0 || to < 0 || from > max || to > max) return Outcome.Err(StorageError.Invalid)
    if (from == to) return Outcome.Ok(playlist)
    val tracks = playlist.tracks.toMutableList()
    tracks.add(to, tracks.removeAt(from))
    return Outcome.Ok(playlist.copy(tracks = tracks, updatedAt = now))
}

fun toggleLikeInUserPlaylist(
    liked: UserPlaylist,
    track: Track,
    now: Long,
    newId: () -> String,
): Outcome<Pair<UserPlaylist, Boolean>, StorageError> {
    val probe = TrackDedupIndex(listOf(track))
    val exists = liked.tracks.any { probe.contains(it) }
    if (!exists && liked.tracks.size >= MAX_USER_PLAYLIST_TRACKS) return Outcome.Err(StorageError.Limit)
    val tracks =
        if (exists) {
            liked.tracks.filter { !probe.contains(it) }
        } else {
            listOf(copyForPlaylist(track, newId)) + liked.tracks
        }
    return Outcome.Ok(liked.copy(tracks = tracks, updatedAt = now) to !exists)
}

fun transferUserTracks(
    from: UserPlaylist,
    to: UserPlaylist,
    trackIds: Set<String>?,
    mode: TransferMode,
    now: Long,
    newId: () -> String,
): Outcome<TransferOutcome, StorageError> {
    if (from.id == to.id) return Outcome.Err(StorageError.Invalid)
    val wanted = if (trackIds == null) from.tracks else from.tracks.filter { it.id.value in trackIds }
    if (wanted.isEmpty()) return Outcome.Err(StorageError.Missing)

    val known = TrackDedupIndex(to.tracks)
    val nextTo = ArrayList(to.tracks)
    val leaving = HashSet<String>()
    var added = 0
    var duplicates = 0
    var kept = 0
    for (track in wanted) {
        if (known.contains(track)) {
            duplicates++
            leaving.add(track.id.value)
        } else if (nextTo.size >= MAX_USER_PLAYLIST_TRACKS) {
            kept++
        } else {
            known.add(track)
            nextTo.add(copyForPlaylist(track, newId))
            added++
            leaving.add(track.id.value)
        }
    }

    val newTo = if (added > 0) to.copy(tracks = nextTo, updatedAt = now) else to
    val newFrom =
        if (mode == TransferMode.Move && leaving.isNotEmpty()) {
            from.copy(tracks = from.tracks.filter { it.id.value !in leaving }, updatedAt = now)
        } else {
            from
        }
    return Outcome.Ok(TransferOutcome(newFrom, newTo, TransferResult(added, duplicates, kept)))
}
