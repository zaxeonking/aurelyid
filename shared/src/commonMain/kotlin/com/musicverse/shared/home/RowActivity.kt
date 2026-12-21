package com.musicverse.shared.home

import com.musicverse.shared.domain.player.PlaybackStatus

/** Keadaan sebuah baris lagu yang sedang aktif (legacy `RowActivity`, `utils/playerStatus.ts`). */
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

/** Penanda equalizer di atas sampul hanya untuk lagu yang sedang diputar atau dijeda (`CoverPlayingBadge`). */
val RowActivity.showsBadge: Boolean get() = this == RowActivity.Playing || this == RowActivity.Paused
