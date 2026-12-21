package com.musicverse.shared.domain.player.proxy

import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Pengukur kecepatan unduh NYATA dari lalu lintas pemutaran (pengambil proxy [ProxyPump]): tiap bacaan dari sumber dicatat
 * (byte, lama menunggu bacaan itu). Waktu menunggu antrean penuh (baca-depan sudah cukup) TIDAK dihitung, jadi angkanya
 * kapasitas jaringan, bukan laju pemutaran. Dipakai untuk (1) memilih penyangga pemain yang lebih hati-hati bila jaringan lambat dan
 * (2) spanduk "Koneksi lemah" tanpa menunggu pemutar macet dulu.
 *
 * Sengaja tanpa kunci: nilai hanya penaksir yang dihaluskan, jadi balapan antar-thread (pengambil lagu sekarang + lagu berikutnya)
 * paling banyak menggeser angka sedikit. Jendela geser: jumlah byte dan waktu dipangkas separuh bila waktu transfer > [WINDOW_NS],
 * jadi angka mengikuti kira-kira 4-8 detik transfer terakhir.
 */
object PlaybackBandwidthMeter {
    /** Di bawah ini = jaringan benar-benar lemah (tak sanggup menyuapi audio ~128 kbps terus-menerus): spanduk + penyangga hati-hati. */
    const val WEAK_BPS: Long = 100_000L

    /** Di bawah ini = pemain diberi penyangga lebih besar sebelum mulai/lanjut main (laju pemutaran biasa ~128-256 kbps). */
    const val CAUTIOUS_BPS: Long = 400_000L

    private const val WINDOW_NS: Long = 8_000_000_000L
    private const val MIN_TRANSFER_NS: Long = 1_000_000_000L
    private val FRESH = 20.seconds

    @Volatile private var accBytes: Long = 0L

    @Volatile private var accNs: Long = 0L

    @Volatile private var lastSample: TimeSource.Monotonic.ValueTimeMark? = null

    /** Dicatat pengambil tiap kali satu bacaan sumber selesai. Sampel sangat kecil/cepat diabaikan. */
    fun recordSample(
        bytes: Long,
        durationNs: Long,
    ) {
        if (bytes <= 0L || durationNs <= 0L) return
        var b = accBytes + bytes
        var n = accNs + durationNs
        if (n > WINDOW_NS) {
            b /= 2
            n /= 2
        }
        accBytes = b
        accNs = n
        lastSample = TimeSource.Monotonic.markNow()
    }

    /** Kecepatan terkini (bit/detik), atau null bila belum cukup data / sudah basi (tidak ada unduhan beberapa detik terakhir). */
    fun estimateBps(): Long? {
        val last = lastSample ?: return null
        if (last.elapsedNow() > FRESH) return null
        val n = accNs
        if (n < MIN_TRANSFER_NS) return null
        return accBytes * 8_000_000_000L / n
    }

    /** Jaringan lemah: ada angka segar dan di bawah [WEAK_BPS]. Tidak ada unduhan = tidak lemah (belum tahu). */
    fun isWeak(): Boolean = estimateBps()?.let { it < WEAK_BPS } ?: false

    /** Perlu penyangga lebih hati-hati: ada angka segar dan di bawah [CAUTIOUS_BPS]. */
    fun isCautious(): Boolean = estimateBps()?.let { it < CAUTIOUS_BPS } ?: false

    /** Untuk tes / saat ganti akun-jaringan. */
    fun reset() {
        accBytes = 0L
        accNs = 0L
        lastSample = null
    }
}
