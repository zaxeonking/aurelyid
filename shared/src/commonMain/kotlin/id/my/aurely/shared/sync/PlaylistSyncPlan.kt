package id.my.aurely.shared.sync

import id.my.aurely.shared.domain.track.Track

data class PlaylistSyncPlan(
    val addToLocal: List<RemoteTrack>,
    val addToRemote: List<Track>,
    val nextBase: Set<String>,
    val skipped: List<SkippedTrack> = emptyList(),
)

fun planPlaylistSync(
    local: List<Track>,
    remote: List<RemoteTrack>,
    base: Set<String>,
    direction: SyncDirection = SyncDirection.TwoWay,
): PlaylistSyncPlan {
    val localIds = HashSet<String>()
    for (track in local) localIds += TrackMatcher.ids(track)
    val remoteIds = HashSet<String>()
    for (item in remote) remoteIds += TrackMatcher.ids(item.track)

    val skipped = ArrayList<SkippedTrack>()

    val addLocal = ArrayList<RemoteTrack>()
    if (direction != SyncDirection.PushOnly) {
        val seen = HashSet<String>()
        for (item in remote) {
            val ids = TrackMatcher.ids(item.track)
            when {
                ids.isEmpty() -> skipped += skippedOf(item.track, SkipReason.NoTitle)
                ids.any { it in localIds } -> Unit
                ids.any { it in base } -> skipped += skippedOf(item.track, SkipReason.RemovedHere)
                ids.any { it in seen } -> skipped += skippedOf(item.track, SkipReason.DuplicateInList)
                else -> {
                    seen += ids
                    addLocal += item
                }
            }
        }
    }

    val addRemote = ArrayList<Track>()
    if (direction != SyncDirection.PullOnly) {
        val seen = HashSet<String>()
        for (track in local) {
            val ids = TrackMatcher.ids(track)
            when {
                ids.isEmpty() -> skipped += skippedOf(track, SkipReason.NoTitle)
                ids.any { it in remoteIds } -> Unit
                ids.any { it in base } -> skipped += skippedOf(track, SkipReason.RemovedThere)
                ids.any { it in seen } -> skipped += skippedOf(track, SkipReason.DuplicateInList)
                else -> {
                    seen += ids
                    addRemote += track
                }
            }
        }
    }

    val next = HashSet<String>()
    if (direction != SyncDirection.PushOnly) {
        next += remoteIds
        for (item in addLocal) next += TrackMatcher.ids(item.track)
    }
    if (direction != SyncDirection.PullOnly) {
        next += localIds
        for (track in addRemote) next += TrackMatcher.ids(track)
    }
    return PlaylistSyncPlan(addLocal, addRemote, next, skipped)
}

fun staleRemoteImports(
    local: List<Track>,
    remote: List<RemoteTrack>,
): List<Track> {
    if (remote.isEmpty()) return emptyList()
    val remoteIds = HashSet<String>()
    for (item in remote) remoteIds += TrackMatcher.ids(item.track)
    val remoteVideoIds = remote.map { it.providerId }.toSet()
    return local.filter { track ->
        track.id.value.startsWith("ytm-") &&
            track.id.value.removePrefix("ytm-") !in remoteVideoIds &&
            TrackMatcher.ids(track).none { it in remoteIds }
    }
}
