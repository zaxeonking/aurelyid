package com.musicverse.shared.domain.player.service

import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerQueueState
import com.musicverse.shared.domain.player.RepeatMode

/**
 * Tampilan "sedang diputar" untuk notifikasi, `MediaSession`, layar kunci, dan (nanti) widget/Android Auto
 * (Fase 12, irisan 12.5). Murni: diturunkan dari [MachineState] + [PlayerQueueState]; tidak ada tipe Android.
 *
 * Padanan `State` di `PlaybackService.java` legacy **[K]**: `playing` = niat memutar (termasuk sedang memuat),
 * `loading` = jeda antar lagu/buffering saat niat memutar, `interrupted` = berhenti karena gangguan (panggilan,
 * app lain). Teks yang dilihat pengguna ("Memuat lagu…") dirakit lapisan platform dari resource (D2), bukan di sini.
 */
data class NowPlaying(
    val hasMedia: Boolean,
    /** Id lagu aktif; berubah = lagu baru (sampul dan metadata dimuat ulang). */
    val trackKey: String,
    val title: String,
    /** Artis apa adanya (tanpa awalan "Memuat lagu…"). */
    val artist: String,
    val album: String,
    val coverUrl: String?,
    /** 0 = tidak diketahui. */
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val loading: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val interrupted: Boolean,
    /** Mode ulang aktif (ikon tombol Ulang di notifikasi). */
    val repeat: RepeatMode = RepeatMode.Off,
    /** Acak aktif (ikon tombol Acak di notifikasi / layar kunci). Dari [PlayerQueueState.shuffle]. */
    val shuffle: Boolean = false,
    /** Lagu aktif ada di Lagu Disukai. Tidak diketahui mesin pemutar; layanan mengisinya dari penyimpanan. */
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

/**
 * Turunkan [NowPlaying]. Tanpa lagu atau status `Idle` = [NowPlaying.None] (layanan berhenti).
 *
 * - `Playing`: memutar, tidak memuat.
 * - `Resolving`/`Loading`/`Buffering`: memutar + memuat HANYA bila pengguna memang ingin memutar
 *   ([MachineState.wantsPlaying]); selain itu dianggap jeda (mis. sesi pulih).
 * - `Paused`/`Ended`/`Error`: tidak memutar. Notifikasi tetap ada (tombol Putar = lanjut/ulang/coba lagi).
 */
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

/** Detik -> milidetik; null untuk NaN, tak hingga, nol, atau negatif. */
private fun millisOf(seconds: Double?): Long? =
    seconds?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * MS_PER_SECOND).toLong() }

private const val MS_PER_SECOND = 1000.0
