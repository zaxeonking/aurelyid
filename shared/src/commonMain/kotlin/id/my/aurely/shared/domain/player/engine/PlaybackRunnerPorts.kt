package id.my.aurely.shared.domain.player.engine

import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.track.Track

sealed interface AudioResolution {
    data class Resolved(
        val audio: ResolvedAudio,
    ) : AudioResolution

    data class Rejected(
        val source: AudioSourceId?,
        val code: PlayerErrorCode,
    ) : AudioResolution

    data class Failed(
        val code: PlayerErrorCode,
    ) : AudioResolution
}

fun interface AudioSourceResolver {
    suspend fun resolve(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution
}

fun interface RecentPlayRecorder {
    suspend fun record(track: Track)
}
