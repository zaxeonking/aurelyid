package com.musicverse.app.playback

import com.musicverse.app.R
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.service.NotificationExtra
import com.musicverse.shared.domain.player.service.NowPlaying

/** Ikon + label satu tombol tambahan sesuai keadaan sekarang (mode ulang, status suka). */
internal data class ExtraSpec(
    val icon: Int,
    val label: Int,
)

internal fun extraSpec(
    extra: NotificationExtra,
    now: NowPlaying,
): ExtraSpec =
    when (extra) {
        NotificationExtra.Repeat ->
            when (now.repeat) {
                RepeatMode.Off -> ExtraSpec(R.drawable.ic_media_repeat_off, R.string.action_repeat_off)
                RepeatMode.Once -> ExtraSpec(R.drawable.ic_media_repeat_once, R.string.action_repeat_once)
                RepeatMode.One -> ExtraSpec(R.drawable.ic_media_repeat_one, R.string.action_repeat_one)
            }
        NotificationExtra.Shuffle ->
            if (now.shuffle) {
                ExtraSpec(R.drawable.ic_media_shuffle_on, R.string.action_shuffle_on)
            } else {
                ExtraSpec(R.drawable.ic_media_shuffle_off, R.string.action_shuffle_off)
            }
        NotificationExtra.Like ->
            if (now.liked) {
                ExtraSpec(R.drawable.ic_media_liked, R.string.player_unlike)
            } else {
                ExtraSpec(R.drawable.ic_media_like, R.string.player_like)
            }
    }
