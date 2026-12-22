package id.my.aurely.shared.home

import id.my.aurely.shared.domain.player.PlaybackStatus

enum class RowActivity { None, Loading, Playing, Paused, Ended, Error }

fun rowActivityOf(status: PlaybackStatus): RowActivity =
    when (status) {
        PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Buffering -> RowActivity.Loading
        PlaybackStatus.Playing -> RowActivity.Playing
        PlaybackStatus.Paused -> RowActivity.Paused
        PlaybackStatus.Ended -> RowActivity.Ended
        PlaybackStatus.Error -> RowActivity.Error
        PlaybackStatus.Idle -> RowActivity.None
    }

val RowActivity.showsBadge: Boolean get() = this == RowActivity.Playing || this == RowActivity.Paused
