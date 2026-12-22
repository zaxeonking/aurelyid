package id.my.aurely.shared.domain.player

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.track.Track

data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int? = null,
    val resolvedAudio: ResolvedAudio? = null,
    val error: MvError.Playback? = null,
    val shuffleOrder: List<Int>? = null,
) {
    fun hasConsistentQueue(): Boolean =
        (currentIndex == null || isValidIndex(queue.size, currentIndex)) &&
            (shuffleOrder == null || isOrderUsable(shuffleOrder, queue.size, currentIndex))
}

data class PlayerQueueState(
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val repeatingOnce: Boolean = false,
    val stopAfterTrack: Boolean = false,
    val crossfadeSeconds: Int = 0,
    val crossfadeSupported: Boolean = true,
)

data class PlayerSnapshot(
    val state: PlaybackState = PlaybackState(),
    val queueState: PlayerQueueState = PlayerQueueState(),
)
