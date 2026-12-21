package com.musicverse.shared.domain.player

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.track.Track

/**
 * State utama pemutar (`AudioPlayerState`, `types/player.ts`). HANYA tipe data: transisi (`playNext`, `addToQueue`,
 * acak, ulang, crossfade) = Fase 11; mesin audio = Fase 12. Tidak ada `init` yang melempar: legacy tidak
 * menegakkan invarian ini, jadi pemanggil memakai [hasConsistentQueue] bila ingin memeriksa.
 */
data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val currentTrack: Track? = null,
    /** Antrean aktif (salinan lagu saat dipilih / Play All). */
    val queue: List<Track> = emptyList(),
    /** Posisi lagu aktif di [queue] (0-based). Satu-satunya sumber posisi playback. */
    val currentIndex: Int? = null,
    /** Hasil endpoint play untuk permintaan terakhir (`playbackInfo` legacy). */
    val resolvedAudio: ResolvedAudio? = null,
    /** Galat pemutaran (legacy `PlayerError{code,message}`; teks pengguna = resource UI, D2 / M15). */
    val error: MvError.Playback? = null,
    /** Permutasi indeks [queue] saat acak aktif; null = acak mati. */
    val shuffleOrder: List<Int>? = null,
) {
    /** [currentIndex] null atau menunjuk ke dalam [queue]; [shuffleOrder] null atau [isOrderUsable]. */
    fun hasConsistentQueue(): Boolean =
        (currentIndex == null || isValidIndex(queue.size, currentIndex)) &&
            (shuffleOrder == null || isOrderUsable(shuffleOrder, queue.size, currentIndex))
}

/**
 * Turunan antrean + preferensi (`PlayerQueueState`). [hasPrevious]/[hasNext] dihitung dari aturan antrean (Fase 11);
 * di sini hanya wadahnya.
 */
data class PlayerQueueState(
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    /** True saat lagu sedang di putaran ulang 1x (mode [RepeatMode.Once]). */
    val repeatingOnce: Boolean = false,
    /** Berhenti saat lagu berjalan selesai (sleep timer "akhir lagu"). */
    val stopAfterTrack: Boolean = false,
    /** Detik; 0 = mati. */
    val crossfadeSeconds: Int = 0,
    /** False bila perangkat tidak bisa mengatur volume audio (crossfade/fade tidak tersedia). */
    val crossfadeSupported: Boolean = true,
)

/** Yang dibaca UI: [state] + turunan antrean (`PlayerSnapshot`). */
data class PlayerSnapshot(
    val state: PlaybackState = PlaybackState(),
    val queueState: PlayerQueueState = PlayerQueueState(),
)
