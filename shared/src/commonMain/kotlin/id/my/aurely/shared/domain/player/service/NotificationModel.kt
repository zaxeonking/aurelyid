package id.my.aurely.shared.domain.player.service

enum class NotificationButton { Previous, Pause, Play, Next, Repeat, Like, Shuffle, Close }

data class NotificationLayout(
    val buttons: List<NotificationButton>,
    val compact: List<Int>,
)

const val MAX_NOTIFICATION_BUTTONS = 5

fun notificationLayoutOf(
    now: NowPlaying,
    extras: List<NotificationExtra> = emptyList(),
): NotificationLayout {
    val buttons = mutableListOf<NotificationButton>()
    var previous = -1
    var next = -1
    if (now.hasPrevious) {
        previous = buttons.size
        buttons += NotificationButton.Previous
    }
    val play = buttons.size
    buttons += if (now.playing) NotificationButton.Pause else NotificationButton.Play
    if (now.hasNext) {
        next = buttons.size
        buttons += NotificationButton.Next
    }
    val closeSlots = if (now.playing) 0 else 1
    val room = (MAX_NOTIFICATION_BUTTONS - buttons.size - closeSlots).coerceAtLeast(0)
    normalizeExtras(extras).take(room).forEach {
        buttons +=
            when (it) {
                NotificationExtra.Repeat -> NotificationButton.Repeat
                NotificationExtra.Like -> NotificationButton.Like
                NotificationExtra.Shuffle -> NotificationButton.Shuffle
            }
    }
    if (!now.playing) buttons += NotificationButton.Close
    return NotificationLayout(buttons, listOf(previous, play, next).filter { it >= 0 })
}

enum class SessionAction { Play, Pause, PlayPause, Stop, SeekTo, SkipToNext, SkipToPrevious }

fun sessionActionsOf(now: NowPlaying): Set<SessionAction> {
    if (!now.hasMedia) return emptySet()
    val actions =
        mutableSetOf(
            SessionAction.Play,
            SessionAction.Pause,
            SessionAction.PlayPause,
            SessionAction.Stop,
        )
    if (now.durationMs > 0L) actions += SessionAction.SeekTo
    if (now.hasNext) actions += SessionAction.SkipToNext
    if (now.hasPrevious) actions += SessionAction.SkipToPrevious
    return actions
}

enum class SessionPlaybackKind { None, Paused, Buffering, Playing }

fun sessionKindOf(now: NowPlaying): SessionPlaybackKind =
    when {
        !now.hasMedia -> SessionPlaybackKind.None
        !now.playing -> SessionPlaybackKind.Paused
        now.loading -> SessionPlaybackKind.Buffering
        else -> SessionPlaybackKind.Playing
    }

fun sessionSpeedOf(now: NowPlaying): Float = if (sessionKindOf(now) == SessionPlaybackKind.Playing) 1f else 0f

const val SWIPE_GRACE_MS = 3L * 60L * 1000L

fun shouldKeepAfterSwipe(
    hasMedia: Boolean,
    interrupted: Boolean,
    waitingForInterruption: Boolean,
    msSinceInterrupted: Long?,
): Boolean {
    if (!hasMedia) return false
    val recent = msSinceInterrupted != null && msSinceInterrupted >= 0L && msSinceInterrupted < SWIPE_GRACE_MS
    return interrupted || waitingForInterruption || recent
}
