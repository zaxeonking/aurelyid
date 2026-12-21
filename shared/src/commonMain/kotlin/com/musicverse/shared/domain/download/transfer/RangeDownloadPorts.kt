package com.musicverse.shared.domain.download.transfer

import com.musicverse.shared.core.policy.RetryPolicy

/**
 * Port berkas sementara `.part` satu lagu (Fase 16.4). Padanan berkas `<tujuan>` + `<tujuan>.meta` milik
 * `NativeDownloader.java`: byte HANYA bertambah, dan ukuran total sumber dicatat terpisah supaya sisa `.part` hanya
 * disambung bila sumbernya sama. Implementasi Android: `FilePartFile` (`androidMain`). Semua metode boleh memblokir
 * (implementasi memindahkan ke dispatcher IO); gagal tulis/baca = [PartFileException].
 */
interface PartFile {
    /** Ukuran berkas sekarang; 0 bila belum ada. */
    suspend fun length(): Long

    /** Kosongkan berkas (buat bila belum ada). Mengembalikan 0. */
    suspend fun truncate(): Long

    /** Pembuka tulis-tambah di akhir berkas. Penelepon wajib menutupnya. */
    suspend fun openAppend(): PartSink

    /** Ukuran total sumber yang dicatat, atau -1 bila tak ada/rusak (padanan `readMeta`). */
    suspend fun readTotal(): Long

    /** Catat ukuran total sumber. Gagal menulis catatan TIDAK fatal (padanan `writeMeta`): boleh ditelan. */
    suspend fun writeTotal(total: Long)

    /** Hapus catatan ukuran (padanan `deleteQuietly(meta)`). */
    suspend fun clearTotal()
}

interface PartSink {
    suspend fun write(
        buffer: ByteArray,
        count: Int,
    )

    suspend fun close()
}

/** Berkas sementara tidak bisa dibuat/ditulis (disk penuh, folder hilang). Bukan gangguan jaringan: tidak diulang. */
class PartFileException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Kode galat `DownloadException` legacy: `CANCELLED` (di sini = pembatalan coroutine, bukan nilai ini),
 * `HTTP_<kode>`, `NETWORK`, `SOURCE_CHANGED`, `IO`.
 */
sealed interface RangeFailure {
    val message: String

    /** Sumber menolak (4xx selain 429, atau 416 setelah satu kali mulai ulang). */
    data class Http(
        val status: Int,
        override val message: String,
    ) : RangeFailure

    /** Putus berulang tanpa kemajuan, atau jaringan tak kembali dalam [RangeTuning.NET_WAIT_MS]. */
    data class Network(
        override val message: String,
    ) : RangeFailure

    /** Ukuran berkas di sumber berubah dua kali: dua berkas berbeda tidak boleh disambung. */
    data class SourceChanged(
        override val message: String,
    ) : RangeFailure

    /** Berkas sementara tidak bisa ditulis. */
    data class Io(
        override val message: String,
    ) : RangeFailure
}

/**
 * Sumber menolak URL karena kedaluwarsa/tak berhak (HTTP 401/403/404/410): pemanggil me-resolve ulang
 * (`/^HTTP_(401|403|404|410)$/` di `downloadOne`).
 */
val RangeFailure.isSourceRejected: Boolean
    get() = this is RangeFailure.Http && status in REJECTED_STATUSES

/**
 * `resumable` di `downloadOne`: `.part` dipertahankan bila gagal karena jaringan atau URL ditolak (bisa disambung
 * dengan URL baru); selain itu dihapus.
 */
val RangeFailure.keepsPartFile: Boolean
    get() = this is RangeFailure.Network || isSourceRejected

private val REJECTED_STATUSES = setOf(401, 403, 404, 410)

sealed interface RangeDownloadResult {
    /** [total] = ukuran dari sumber, atau ukuran berkas bila sumber tak menyebutnya. [resumed] = menyambung sisa. */
    data class Done(
        val bytes: Long,
        val total: Long,
        val resumed: Boolean,
    ) : RangeDownloadResult

    data class Failed(
        val failure: RangeFailure,
    ) : RangeDownloadResult
}

/** Angka `NativeDownloader.java` **[K]**. */
object RangeTuning {
    /** Potongan Range; YouTube membatasi laju untuk rentang besar. */
    const val RANGE_CHUNK: Long = 4L * 1024L * 1024L

    /** Gagal berturut-turut TANPA tambahan byte sebelum menyerah. */
    const val MAX_FAILS: Int = 10

    /** Lama maksimum menunggu jaringan kembali pada satu kali putus. */
    const val NET_WAIT_MS: Long = 5L * 60_000L
    const val NET_POLL_MS: Long = 500L

    /** Selang minimum antar laporan kemajuan. */
    const val REPORT_EVERY_MS: Long = 250L

    const val READ_BUF_BYTES: Int = 32 * 1024

    /** `NetWatch.backoff`: min(5000, 500 x percobaan). */
    val BACKOFF = RetryPolicy(maxRetries = MAX_FAILS, baseDelayMs = 500L, maxDelayMs = 5_000L)
}
