package com.musicverse.shared.domain.player

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.track.Track

/**
 * Semua masukan ke state machine playback (Fase 11). Satu-satunya pintu masuk = [PlaybackCoordinator.dispatch].
 * Aturan inti: status `Playing` HANYA berubah dari [EngineEvent.Playing]; tidak ada aksi pengguna, hasil resolve,
 * atau perintah play yang membuatnya `Playing`.
 */
sealed interface PlayerEvent

/** Aksi pengguna / sistem lain yang meminta sesuatu (UI, notifikasi, widget, Android Auto). */
sealed interface UserAction : PlayerEvent {
    /** Putar [queue] mulai [index] (Play All, putar playlist, ketuk lagu). Indeks tidak sah = diabaikan. */
    data class PlayQueue(
        val queue: List<Track>,
        val index: Int,
        val startAtSeconds: Double = 0.0,
    ) : UserAction

    /** Putar lagu di antrean aktif pada [index] (ketuk "Berikutnya"). */
    data class PlayQueueItem(
        val index: Int,
    ) : UserAction

    data object Pause : UserAction

    data object Resume : UserAction

    /** Tombol jeda/lanjut: jeda bila aktif, selain itu lanjut / ulang / coba lagi. */
    data object TogglePlayPause : UserAction

    data class Seek(
        val seconds: Double,
    ) : UserAction

    data object Next : UserAction

    data object Previous : UserAction

    /** Coba lagi dari status `Error`, dari posisi terakhir. */
    data object Retry : UserAction

    /** Tutup pemutar: kembali ke `Idle`, antrean dikosongkan, sesi tersimpan dihapus. */
    data object Stop : UserAction

    data class AddToQueue(
        val track: Track,
        val position: QueuePosition,
        val fromSearch: Boolean,
    ) : UserAction

    data class MoveUpcoming(
        val from: Int,
        val to: Int,
    ) : UserAction

    data class RemoveUpcoming(
        val at: Int,
    ) : UserAction

    data object ToggleShuffle : UserAction

    data object CycleRepeat : UserAction

    data class SetStopAfterTrack(
        val enabled: Boolean,
    ) : UserAction

    data class SetCrossfade(
        val seconds: Int,
    ) : UserAction

    /** Pulihkan sesi tersimpan sebagai `Paused` tanpa audio dimuat (hanya bila masih `Idle`). */
    data class RestoreSession(
        val session: SavedSession,
        val prefs: PlayerPrefs,
    ) : UserAction
}

/**
 * Laporan mesin audio. [loadId] = nilai pada efek [PlaybackEffect.Load] yang dilaporkan; laporan dengan [loadId]
 * lama (muatan sebelumnya) diabaikan.
 */
sealed interface EngineEvent : PlayerEvent {
    val loadId: Long

    data class Playing(
        override val loadId: Long,
    ) : EngineEvent

    /** Mesin kehabisan data (`waiting`). */
    data class Waiting(
        override val loadId: Long,
    ) : EngineEvent

    /** Dijeda DARI LUAR (tombol media, notifikasi). Jeda karena perintah kita sendiri sudah dicatat saat dikirim. */
    data class Paused(
        override val loadId: Long,
    ) : EngineEvent

    data class Ended(
        override val loadId: Long,
    ) : EngineEvent

    data class Failed(
        override val loadId: Long,
        val code: PlayerErrorCode,
    ) : EngineEvent

    /** Posisi/durasi (beberapa kali per detik; hanya mengubah angka, bukan status). */
    data class Time(
        override val loadId: Long,
        val positionSeconds: Double,
        val durationSeconds: Double?,
        val seekable: Boolean,
    ) : EngineEvent
}

/** Jawaban resolver audio ([PlaybackEffect.Resolve]); [requestId] harus cocok dengan permintaan aktif. */
sealed interface ResolverEvent : PlayerEvent {
    val requestId: Long

    data class Resolved(
        override val requestId: Long,
        val audio: ResolvedAudio,
    ) : ResolverEvent

    data class Failed(
        override val requestId: Long,
        val code: PlayerErrorCode,
    ) : ResolverEvent

    /**
     * Sumber ditolak setelah ditemukan (klip/cuplikan atau tidak cocok, keputusan Fase 18): minta ulang dengan
     * [source] dihindari, maks. [PlaybackPolicy.MISMATCH_RETRY_MAX] kali.
     */
    data class Rejected(
        override val requestId: Long,
        val source: AudioSourceId?,
        val code: PlayerErrorCode,
    ) : ResolverEvent
}

/** Gangguan dan lingkungan dari sistem operasi. */
sealed interface SystemEvent : PlayerEvent {
    /**
     * Fokus audio hilang. [transient] = sementara (panggilan, navigasi); false = permanen (app lain mengambil alih).
     * Keduanya sama di mesin: jeda, lalu lanjut otomatis saat [AudioFocusGained] (perilaku legacy).
     */
    data class AudioFocusLost(
        val transient: Boolean,
    ) : SystemEvent

    data object AudioFocusGained : SystemEvent

    /** Output audio menjadi "berisik" (headset dicabut, Bluetooth putus): jeda, JANGAN lanjut otomatis. */
    data object BecameNoisy : SystemEvent

    data class NetworkChanged(
        val online: Boolean,
    ) : SystemEvent

    data object AppBackgrounded : SystemEvent

    data object AppForegrounded : SystemEvent
}

/** Jenis timer yang diminta state machine ([PlaybackEffect.StartTimer]); pelaksana mengirim [TimerFired]. */
enum class TimerKind { ResolveRetry, LoadTimeout, BufferingGrace, StreamRetry, NetworkWait }

data class TimerFired(
    val kind: TimerKind,
    val token: Long,
) : PlayerEvent

/** Perintah keluar dari state machine; dijalankan pelaksana (coordinator + port Fase 12/15/18). */
sealed interface PlaybackEffect {
    /** Minta resolver audio. Jawab dengan [ResolverEvent] ber-[requestId] sama. */
    data class Resolve(
        val requestId: Long,
        val track: Track,
        val avoid: Set<AudioSourceId>,
    ) : PlaybackEffect

    /** Muat audio ke mesin. [loadId] dipakai mesin pada setiap [EngineEvent]. */
    data class Load(
        val loadId: Long,
        val audio: ResolvedAudio,
        val startAtSeconds: Double,
        val autoplay: Boolean,
    ) : PlaybackEffect

    data object EnginePlay : PlaybackEffect

    data object EnginePause : PlaybackEffect

    data object EngineStop : PlaybackEffect

    data class EngineSeek(
        val seconds: Double,
    ) : PlaybackEffect

    data class StartTimer(
        val kind: TimerKind,
        val token: Long,
        val delayMs: Long,
    ) : PlaybackEffect

    data class CancelTimer(
        val kind: TimerKind,
    ) : PlaybackEffect

    /** Siapkan lagu berikutnya (jeda coba ulang preload = Fase 15). */
    data class Preload(
        val track: Track,
    ) : PlaybackEffect

    /** Catat ke "Baru diputar"/log: dikirim sekali per lagu, setelah mesin MENGONFIRMASI berjalan. */
    data class RecordRecentPlay(
        val track: Track,
    ) : PlaybackEffect

    /** Simpan antrean/indeks/urutan acak/posisi/prefs (`PlayerSessionRepository`). */
    data object PersistSession : PlaybackEffect

    data object ClearSession : PlaybackEffect
}
