package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.track.Track

/**
 * Penutup sampai resolver nyata ada (Fase 18): selalu gagal dengan [PlayerErrorCode.ResolveFailed]. Dengan ini
 * `PlaybackHost` bisa dirakit dan layanan/notifikasi diuji di perangkat, tetapi lagu belum akan berbunyi.
 */
object UnavailableAudioSourceResolver : AudioSourceResolver {
    override suspend fun resolve(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution = AudioResolution.Failed(PlayerErrorCode.ResolveFailed)
}
