package com.musicverse.shared.domain.player.service

/**
 * Port wake lock (`PARTIAL_WAKE_LOCK` di Android). Tidak dihitung-referensi: [acquire] kedua mengganti batas
 * waktunya.
 */
interface WakeLockPort {
    val isHeld: Boolean

    /** Pegang paling lama [timeoutMs]; sistem melepasnya sendiri sesudah itu. */
    fun acquire(timeoutMs: Long)

    fun release()
}

/**
 * Pengatur wake lock pemutar (Fase 12, irisan 12.5). Selalu berbatas waktu supaya tidak bocor bila layanan mati
 * tanpa sempat melepas (legacy memegang tanpa batas saat memutar **[K]**; beda sengaja **[I]**).
 *
 * - Memutar: dipegang, diperbarui tiap [PLAYING_REFRESH_MS] lewat [refresh] (dipanggil ticker layanan).
 * - Tidak memutar tetapi ada [holdFor] aktif (menunggu gangguan selesai, [AudioFocusController] 12.4): dipegang
 *   sampai habis; CPU tidak tidur sehingga pengecekan lanjut-otomatis tetap berjalan saat layar mati.
 * - Selain itu: dilepas.
 *
 * Satu thread (dispatcher coordinator, D12-5).
 */
class WakeLockHolder(
    private val port: WakeLockPort,
    private val elapsedMs: () -> Long,
) {
    private enum class Mode { None, Playing, Hold }

    private var playing = false
    private var holdUntil = 0L
    private var mode = Mode.None
    private var acquiredAt = 0L
    private var appliedHoldUntil = 0L

    fun setPlaying(value: Boolean) {
        playing = value
        evaluate()
    }

    /** Minta wake lock selama [ms] dari sekarang (yang lebih panjang menang). [ms] <= 0 diabaikan. */
    fun holdFor(ms: Long) {
        if (ms <= 0L) return
        holdUntil = maxOf(holdUntil, elapsedMs() + ms)
        evaluate()
    }

    /** Periksa ulang (ticker layanan): memperbarui batas waktu saat memutar, melepas bila hold habis. */
    fun refresh() = evaluate()

    fun releaseAll() {
        playing = false
        holdUntil = 0L
        evaluate()
    }

    private fun evaluate() {
        val now = elapsedMs()
        when {
            playing ->
                if (mode != Mode.Playing || !port.isHeld || now - acquiredAt >= PLAYING_REFRESH_MS) {
                    port.acquire(PLAYING_WAKE_MS)
                    mode = Mode.Playing
                    acquiredAt = now
                }
            holdUntil > now ->
                if (mode != Mode.Hold || !port.isHeld || holdUntil != appliedHoldUntil) {
                    port.acquire(holdUntil - now)
                    mode = Mode.Hold
                    acquiredAt = now
                    appliedHoldUntil = holdUntil
                }
            else ->
                if (mode != Mode.None || port.isHeld) {
                    port.release()
                    mode = Mode.None
                }
        }
    }

    companion object {
        /** Batas satu pemegangan saat memutar. */
        const val PLAYING_WAKE_MS = 60L * 60L * 1000L

        /** Selang memperbarui batas waktu saat memutar (setengah dari [PLAYING_WAKE_MS]). */
        const val PLAYING_REFRESH_MS = 30L * 60L * 1000L
    }
}
