package com.musicverse.shared.domain.download.run

import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.QueueEffect
import com.musicverse.shared.domain.download.transfer.RangeDownloadResult
import com.musicverse.shared.domain.download.transfer.RangeProgress
import com.musicverse.shared.domain.track.Track

/**
 * Port Fase 16.7: semua yang dibutuhkan [DownloadJobRunner] dan [DownloadQueueController] dari luar (jaringan, berkas,
 * sistem). Implementasi Android ada di `androidMain` dan `androidApp`; `commonMain` tidak menyebut tipe Android.
 */

/** Permintaan sumber audio untuk SATU unduhan (`fetchPlaybackInfo` dengan `strict: true`, tanpa pilihan manual). */
class DownloadSourceRequest(
    val track: Track,
    /** Sumber yang sudah gagal/tidak cocok untuk lagu ini pada putaran ini (`avoid`). */
    val avoid: Set<AudioSourceId>,
    val quality: DownloadQuality,
    val thirdPartyFallback: Boolean,
)

/**
 * URL stream ASLI sumber (bukan proxy pemutaran) dan bekal pemeriksaan. [url] sementara dan tidak pernah disimpan;
 * [toString] sengaja tidak memuatnya. [remoteSeconds] = durasi menurut sumber sebelum diunduh (`probedDuration`).
 */
class ResolvedDownloadSource(
    val url: String,
    val userAgent: String?,
    val source: AudioSourceId?,
    val remoteSeconds: Double?,
    /** Sampul cadangan bila `track.coverUrl` kosong (`info.cover`). */
    val coverUrl: String?,
    /** Sumber ini PILIHAN MANUAL pengguna (pin): mutlak, jadi hanya integritas berkas yang diperiksa, bukan durasi/bitrate lagu. */
    val manual: Boolean = false,
) {
    override fun toString(): String = "ResolvedDownloadSource(source=$source, remoteSeconds=$remoteSeconds)"
}

/** Padanan kode `SpotifyApiError` yang dibedakan `downloadOne`: [Transient] dicoba lagi, dua lainnya tidak. */
enum class SourceFailureKind {
    /** `no_audio`: lagu tak punya audio. Gagal langsung. */
    NoAudio,

    /** `clip_only`: semua sumber ditolak karena tidak cocok (cuplikan/lagu lain). Putaran baru, maks. 5 kali. */
    ClipOnly,

    /** Gangguan sesaat (jaringan, 5xx). Dicoba lagi dengan jeda naik. */
    Transient,
}

sealed interface DownloadSourceResult {
    data class Found(
        val source: ResolvedDownloadSource,
    ) : DownloadSourceResult

    data class Failed(
        val kind: SourceFailureKind,
        val message: String,
    ) : DownloadSourceResult
}

/** Penyelesai sumber unduhan (`fetchPlaybackInfo`). Nyata = Fase 18. Pembatalan = pembatalan coroutine. */
fun interface DownloadSourceResolver {
    suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult
}

/**
 * Penutup sampai penyelesai nyata ada (D16-3, Fase 18): selalu gagal. Antrean, notifikasi, dan penyelesaian bisa diuji
 * di perangkat, tetapi unduhan nyata belum berjalan.
 */
object UnavailableDownloadResolver : DownloadSourceResolver {
    const val MESSAGE: String = "The download source is not available in this version."

    override suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult =
        DownloadSourceResult.Failed(SourceFailureKind.NoAudio, MESSAGE)
}

/** Mengunduh satu berkas ke `.part` yang bisa disambung (`NativeDownloader`) dan membuang sisanya. */
interface FileTransferPort {
    suspend fun download(
        key: String,
        url: String,
        userAgent: String?,
        progress: RangeProgress?,
    ): RangeDownloadResult

    /** Buang `.part` dan catatan ukurannya (`safeDeletePart`); aman bila tak ada. */
    suspend fun deletePart(key: String)
}

/** Membaca syarat Wi-Fi/cas (`readConnectionType`, `readCharging`). Yang tak terbaca = false (tidak memblokir). */
fun interface DownloadConditionsReader {
    suspend fun read(): DownloadConditions
}

data class DownloadConditions(
    /** Koneksi seluler. */
    val cellular: Boolean,
    /** HP tidak dicas. */
    val unplugged: Boolean,
)

/** Menampilkan notifikasi progres (`showDownloadProgress`). Tidak boleh memblokir; izin ditolak = diam. */
fun interface DownloadNotifier {
    fun show(notification: QueueEffect.Notify)
}

/** Meminta izin notifikasi (Android 13+). Dipanggil SEKALI per proses oleh pengendali. */
fun interface NotificationPermissionPort {
    suspend fun requestOnce()
}

/** Menyimpan lirik bersama unduhan (`fetchAndSaveLyrics`), usaha terbaik. Nyata = Fase 17. */
fun interface DownloadLyricsSaver {
    suspend fun save(
        track: Track,
        key: String,
    )
}

/** Tanpa penyimpan lirik (sebelum Fase 17). */
object NoDownloadLyrics : DownloadLyricsSaver {
    override suspend fun save(
        track: Track,
        key: String,
    ) = Unit
}

/** Hasil mengambil video pendamping. */
enum class VideoFetch {
    /** Video lengkap dan siap disimpan (tahap sementara). */
    Done,

    /** Episode ini tidak punya video yang bisa diambil: lanjut audio saja, bukan galat. */
    Unavailable,

    /** Gagal (jaringan, disk): lanjut audio saja. */
    Failed,
}

/**
 * Video episode podcast yang diunduh BERSAMA audio dalam satu pekerjaan: kemajuan keduanya digabung jadi satu persen,
 * dan video baru "disimpan" ([commit]) bersamaan dengan audionya selesai. Sebelum itu video hanya berupa berkas
 * sementara, jadi tidak pernah ada video (atau audio) yang tersimpan sendirian lebih dulu.
 */
interface VideoCompanionPort {
    /** Id video bila pengguna memilih video untuk [key] dan [track] punya id video; selain itu null. */
    fun planFor(
        track: Track,
        key: String,
    ): String?

    /**
     * Mengambil video ke berkas sementara. Berkas sementara yang sudah lengkap dipakai lagi (putaran ulang audio tidak
     * mengunduh video dua kali). Tidak melempar selain pembatalan.
     */
    suspend fun fetch(
        videoId: String,
        key: String,
        progress: RangeProgress,
    ): VideoFetch

    /** Jadikan video sementara sebagai video tersimpan; dipanggil saat audio selesai difinalkan. */
    fun commit(
        videoId: String,
        key: String,
    )

    /** Buang video sementara dan pilihan video untuk [key] (lagu gagal total). */
    fun discard(
        videoId: String,
        key: String,
    )
}
