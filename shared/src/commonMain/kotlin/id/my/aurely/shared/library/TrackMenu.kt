package id.my.aurely.shared.library

import id.my.aurely.shared.domain.player.QueueAddResult
import id.my.aurely.shared.domain.player.QueuePosition
import id.my.aurely.shared.domain.player.QueueSnapshot
import id.my.aurely.shared.domain.player.addToQueue
import id.my.aurely.shared.domain.track.Track

enum class TrackMenuItem {
    PlayNow,
    PlayNext,
    AddToQueue,
    SaveToPlaylist,
    CopyToPlaylist,
    MoveToPlaylist,
    MoveAll,
    RemoveFromPlaylist,
    ReleasePin,
    StartRadio,

    Download,
}

data class TrackMenuEntry(
    val item: TrackMenuItem,
    val enabled: Boolean = true,
)

data class MenuQueueContext(
    val queue: QueueSnapshot,
    val currentTrack: Track?,
)

fun QueueSnapshot.currentTrackOrNull(): Track? = index?.let { queue.getOrNull(it) }

fun isCurrentTrack(
    snapshot: QueueSnapshot,
    track: Track,
): Boolean = snapshot.currentTrackOrNull()?.id == track.id

private fun MenuQueueContext.isCurrent(track: Track): Boolean = currentTrack?.id == track.id

fun trackMenuEntries(
    track: Track,
    ctx: MenuQueueContext,
    inSource: Boolean,
    hasPin: Boolean = false,
    fromSearch: Boolean = false,
    canDownload: Boolean = false,
): List<TrackMenuEntry> {
    return buildList {
        add(TrackMenuEntry(TrackMenuItem.PlayNow))
        add(TrackMenuEntry(TrackMenuItem.PlayNext))
        if (!ctx.isCurrent(track)) add(TrackMenuEntry(TrackMenuItem.AddToQueue))
        add(TrackMenuEntry(TrackMenuItem.SaveToPlaylist))
        if (inSource) {
            add(TrackMenuEntry(TrackMenuItem.CopyToPlaylist))
            add(TrackMenuEntry(TrackMenuItem.MoveToPlaylist))
            add(TrackMenuEntry(TrackMenuItem.MoveAll))
            add(TrackMenuEntry(TrackMenuItem.RemoveFromPlaylist))
        }
        if (hasPin) add(TrackMenuEntry(TrackMenuItem.ReleasePin))
        add(TrackMenuEntry(TrackMenuItem.StartRadio))
        if (canDownload) add(TrackMenuEntry(TrackMenuItem.Download))
    }
}

fun previewQueueAdd(
    snapshot: QueueSnapshot,
    track: Track,
    position: QueuePosition,
    fromSearch: Boolean = false,
): QueueAddResult = addToQueue(snapshot, track, position, fromSearch).result ?: QueueAddResult.Blocked
