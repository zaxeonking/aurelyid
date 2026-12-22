package id.my.aurely.shared.library

import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.player.QueueAddResult
import id.my.aurely.shared.domain.track.Track

enum class SwipeDirection { Right, Left }

enum class SwipeAction { AddToQueue, ToggleLike, ToggleSelect, None }

fun swipeActionFor(
    selecting: Boolean,
    direction: SwipeDirection,
    isCurrent: Boolean = false,
): SwipeAction =
    when {
        selecting -> SwipeAction.ToggleSelect
        direction == SwipeDirection.Right -> if (isCurrent) SwipeAction.None else SwipeAction.AddToQueue
        else -> SwipeAction.ToggleLike
    }

const val SWIPE_EDGE_DP = 24f

fun isInSwipeEdgeZone(
    x: Float,
    width: Float,
    edge: Float,
): Boolean = x < edge || x > width - edge

enum class SwipeHint { Select, Unselect, Offline, Queue, Like, Unlike, Builtin, Playing }

fun swipeHintFor(
    selecting: Boolean,
    direction: SwipeDirection,
    selected: Boolean,
    liked: Boolean,
    offlineBlocked: Boolean,
    isCurrent: Boolean = false,
): SwipeHint =
    when (swipeActionFor(selecting, direction, isCurrent)) {
        SwipeAction.ToggleSelect -> if (selected) SwipeHint.Unselect else SwipeHint.Select
        SwipeAction.AddToQueue -> if (offlineBlocked) SwipeHint.Offline else SwipeHint.Queue
        SwipeAction.None -> SwipeHint.Playing
        SwipeAction.ToggleLike -> if (liked) SwipeHint.Unlike else SwipeHint.Like
    }

fun queueResultKey(result: QueueAddResult): String =
    when (result) {
        QueueAddResult.Started -> "started"
        QueueAddResult.Added -> "added"
        QueueAddResult.Moved -> "moved"
        QueueAddResult.Duplicate -> "duplicate"
        QueueAddResult.Current -> "current"
        QueueAddResult.Blocked -> "blocked"
        QueueAddResult.WrongKind -> "wrong_kind"
    }

fun queueResultPositive(result: QueueAddResult): Boolean = result == QueueAddResult.Added || result == QueueAddResult.Moved

fun isOfflineBlocked(
    online: Boolean,
    downloadedKeys: Set<String>,
    track: Track,
): Boolean = !online && downloadKeyOf(track) !in downloadedKeys
