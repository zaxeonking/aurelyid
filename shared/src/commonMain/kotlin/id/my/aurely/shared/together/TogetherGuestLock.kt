package id.my.aurely.shared.together

import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.UserAction

fun isGuestLockedAction(event: PlayerEvent): Boolean =
    when (event) {
        UserAction.Pause,
        UserAction.Resume,
        UserAction.TogglePlayPause,
        UserAction.Next,
        UserAction.Previous,
        UserAction.ToggleShuffle,
        UserAction.CycleRepeat,
        is UserAction.Seek,
        is UserAction.PlayQueueItem,
        -> true
        else -> false
    }

fun TogetherStatus.locksGuestControls(): Boolean =
    when (this) {
        is TogetherStatus.InRoom -> role == TogetherRole.Guest
        is TogetherStatus.Reconnecting -> role == TogetherRole.Guest
        else -> false
    }
