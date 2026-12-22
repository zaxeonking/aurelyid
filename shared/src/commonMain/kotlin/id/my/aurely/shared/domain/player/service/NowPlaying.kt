package id.my.aurely.shared.domain.player.service

import id.my.aurely.shared.domain.player.MachineState
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.PlayerQueueState
import id.my.aurely.shared.domain.player.RepeatMode

data class NowPlaying(
    val hasMedia: Boolean,
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val loading: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val interrupted: Boolean,
    val repeat: RepeatMode = RepeatMode.Off,
    val shuffle: Boolean = false,
    val liked: Boolean = false,
) {
    companion object {
        val None =
            NowPlaying(
                hasMedia = false,
                trackKey = "",
                title = "",
                artist = "",
                album = "",
                coverUrl = null,
                durationMs = 0L,
                positionMs = 0L,
                playing = false,
                loading = false,
                hasPrevious = false,
                hasNext = false,
                interrupted = false,
            )
    }
}

fun nowPlayingOf(
    state: MachineState,
    queue: PlayerQueueState,
): NowPlaying {
    val track = state.playback.currentTrack
    val status = state.status
    if (track == null || status == PlaybackStatus.Idle) return NowPlaying.None
    val busy =
        status == PlaybackStatus.Resolving || status == PlaybackStatus.Loading || status == PlaybackStatus.Buffering
    val playing = status == PlaybackStatus.Playing || (busy && state.wantsPlaying)
    val loading = busy && state.wantsPlaying
    val duration = millisOf(state.durationSeconds) ?: track.durationSeconds?.let { millisOf(it.toDouble()) } ?: 0L
    val rawPosition = millisOf(state.positionSeconds) ?: 0L
    val position = if (duration > 0L) minOf(rawPosition, duration) else rawPosition
    return NowPlaying(
        hasMedia = true,
        trackKey = track.id.value,
        title = track.title,
        artist = track.artistText,
        album = track.album,
        coverUrl = track.coverUrl,
        durationMs = duration,
        positionMs = position,
        playing = playing,
        loading = loading,
        hasPrevious = queue.hasPrevious,
        hasNext = queue.hasNext,
        interrupted = state.interruption != null,
        repeat = queue.repeat,
        shuffle = queue.shuffle,
    )
}

private fun millisOf(seconds: Double?): Long? =
    seconds?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * MS_PER_SECOND).toLong() }

private const val MS_PER_SECOND = 1000.0
