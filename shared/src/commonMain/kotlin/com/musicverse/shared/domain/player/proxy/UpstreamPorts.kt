package com.musicverse.shared.domain.player.proxy

import com.musicverse.shared.core.policy.RetryPolicy

/** Gangguan jaringan (sambung/baca gagal, batas waktu): layak dicoba ulang. */
class UpstreamIoException(
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Sumber membalas kode yang tidak layak diulang (403/404/410: tautan kedaluwarsa/ditolak) **[K]**. */
class UpstreamStatusException(
    val code: Int,
) : Exception("HTTP $code")

interface UpstreamBody {
    /** Baca paling banyak [max] byte ke [buffer]; -1 = habis. Lempar [UpstreamIoException] bila sumber putus. */
    suspend fun read(
        buffer: ByteArray,
        max: Int,
    ): Int

    /** Lewati paling banyak [count] byte; mengembalikan yang terlewati (<= 0 = tidak bisa lagi). */
    suspend fun skip(count: Long): Long
}

/**
 * Respons sumber yang sudah terbuka (status APA PUN). [close] harus aman dipanggil berkali-kali dan dari thread lain
 * (menghentikan bacaan yang sedang menggantung).
 */
class UpstreamOpened(
    val status: Int,
    val contentType: String?,
    val contentRange: String?,
    /** -1 = tidak diketahui. */
    val contentLength: Long,
    val body: UpstreamBody,
    private val onClose: () -> Unit,
) {
    fun close() = onClose()
}

/** Satu permintaan `Range: bytes=from-to` ke sumber. Lempar [UpstreamIoException] bila gagal tersambung. */
interface UpstreamPort {
    suspend fun open(
        from: Long,
        to: Long,
    ): UpstreamOpened
}

/** Angka `StreamProxy.java` legacy **[K]**. */
object ProxyTuning {
    /** Gagal berturut-turut TANPA kemajuan sebelum menyerah. */
    const val MAX_FAILS: Int = 8

    /** Lama maksimum menunggu jaringan kembali pada satu kali putus. */
    const val NET_WAIT_MS: Long = 90_000L
    const val NET_POLL_MS: Long = 500L

    /** Baca-depan: 256 x 16 KB = 4 MB di RAM. */
    const val READAHEAD_BUFS: Int = 256
    const val READ_BUF_BYTES: Int = 16 * 1024

    /** `NetWatch.backoff`: min(5000, 500 * percobaan). */
    val BACKOFF = RetryPolicy(maxRetries = MAX_FAILS, baseDelayMs = 500L, maxDelayMs = 5_000L)
}
