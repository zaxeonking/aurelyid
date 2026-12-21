package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.track.Track

/** Hasil satu permintaan resolver audio. Dipetakan 1:1 ke `ResolverEvent`. */
sealed interface AudioResolution {
    data class Resolved(
        val audio: ResolvedAudio,
    ) : AudioResolution

    /** Sumber ditemukan tetapi ditolak (klip/tidak cocok); [source] dihindari pada permintaan berikutnya. */
    data class Rejected(
        val source: AudioSourceId?,
        val code: PlayerErrorCode,
    ) : AudioResolution

    data class Failed(
        val code: PlayerErrorCode,
    ) : AudioResolution
}

/**
 * Port resolver audio. Implementasi nyata = Fase 18 (`AudioSourceResolver`). Fungsi ini boleh lama; runner
 * membatalkannya (coroutine dibatalkan) bila ada permintaan baru, jadi implementasi harus kooperatif terhadap
 * pembatalan dan TIDAK menelan `CancellationException`.
 */
fun interface AudioSourceResolver {
    suspend fun resolve(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution
}

/** Port pencatat "Baru diputar" + log. Adaptor ke `LibraryRepository.addRecent`/`PlayLogRepository` dibuat di `PlaybackHost`. */
fun interface RecentPlayRecorder {
    suspend fun record(track: Track)
}
