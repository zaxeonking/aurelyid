package id.my.aurely.shared.domain.player.engine

import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.track.Track

object UnavailableAudioSourceResolver : AudioSourceResolver {
    override suspend fun resolve(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution = AudioResolution.Failed(PlayerErrorCode.ResolveFailed)
}
