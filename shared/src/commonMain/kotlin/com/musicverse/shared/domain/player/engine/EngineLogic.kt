package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode

/**
 * Logika murni mesin audio Android (Fase 12, irisan 12.3) yang dipisah dari Media3 supaya bisa dites tanpa
 * perangkat. Semua angka bertanda **[K]** dikutip dari `PlaybackService.java` legacy 0.5.54.7.
 */
object EngineLogic {
    /** Kode galat Media3 (`PlaybackException.ERROR_CODE_*`). Dicocokkan dengan Media3 oleh tes `androidHostTest`. */
    const val ERROR_PARSING_CONTAINER_UNSUPPORTED: Int = 3003
    const val ERROR_DECODING_FORMAT_UNSUPPORTED: Int = 4005

    /**
     * Padanan `mapError` **[K]**: container/format tidak didukung -> [PlayerErrorCode.Unsupported]; 2000..2999 (I/O,
     * jaringan) -> [PlayerErrorCode.Network]; 3000..5999 (parsing, decoder, audio track) -> [PlayerErrorCode.Decode];
     * selain itu [PlayerErrorCode.Unknown]. (Legacy: kode 4 / 2 / 3 / 5.)
     */
    fun mapErrorCode(code: Int): PlayerErrorCode =
        when {
            code == ERROR_PARSING_CONTAINER_UNSUPPORTED || code == ERROR_DECODING_FORMAT_UNSUPPORTED ->
                PlayerErrorCode.Unsupported
            code in 2000..2999 -> PlayerErrorCode.Network
            code in 3000..5999 -> PlayerErrorCode.Decode
            else -> PlayerErrorCode.Unknown
        }

    /** Percobaan baca ulang per beban (`RetryPolicy` legacy: 12) **[K]**. */
    const val LOAD_RETRY_COUNT: Int = 12

    /** HTTP 4xx selain 408/429 tidak diulang (`RetryPolicy.getRetryDelayMsFor`) **[K]**. */
    fun isRetryableHttpStatus(status: Int): Boolean = !(status in 400..499 && status != 408 && status != 429)

    /** Tautan stream ditolak server video (401/403/410): klien pembuatnya dilewati 10 menit (`markClientRejected`). */
    fun isUrlRejectedStatus(status: Int): Boolean = status == 401 || status == 403 || status == 410

    /** Server menolak tautan (401/403/404/410): kedaluwarsa atau klien ditolak (`isRejectedByServer`) **[K]**. */
    fun isRejectedStatus(status: Int): Boolean = status == 401 || status == 403 || status == 404 || status == 410

    /**
     * Posisi untuk membuka ulang sumber (`resumePos`) **[K]**: setelah galat saat seek/di ujung stream ExoPlayer bisa
     * melapor ~0; pakai posisi valid terakhir bila yang dilaporkan jelas keliru.
     */
    fun resumePositionMs(
        currentMs: Long,
        lastPositionMs: Long,
    ): Long {
        val cur = maxOf(0L, currentMs)
        return if (cur <= 500L && lastPositionMs > 5_000L) lastPositionMs else cur
    }

    /**
     * Padanan `domainKey` **[K]**: dua label terakhir host (`a.b.example.com` -> `example.com`); host satu label
     * dikembalikan apa adanya; tidak bisa diurai -> "".
     */
    fun domainKey(url: String): String {
        val afterScheme = url.substringAfter("://", missingDelimiterValue = "")
        if (afterScheme.isEmpty()) return ""
        var authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
        authority = authority.substringAfterLast('@')
        val host =
            if (authority.startsWith("[")) {
                authority.substringBefore(']') + "]"
            } else {
                authority.substringBefore(':')
            }
        if (host.isEmpty()) return ""
        val parts = host.split('.')
        return if (parts.size >= 2) parts[parts.size - 2] + "." + parts[parts.size - 1] else host
    }
}

/** Tindakan yang diminta [StallLadder]. */
enum class StallAction {
    None,

    /** Anak tangga 1: buka ulang sumber yang sama di posisi sekarang (koneksi baru). */
    Reopen,

    /** Anak tangga 2: pindah ke proxy bila masih langsung dan proxy ada; selain itu buka ulang lagi. */
    ProxyOrReopen,

    /** Anak tangga 3: laporkan `Failed(Network)` agar `recover` Fase 11 meminta tautan baru. */
    FailNetwork,

    /** Macet di ujung lagu (<= 4 dtk sisa): anggap selesai. */
    Ended,
}

/**
 * Tangga pemulihan macet (T2, `handleStall` legacy) **[K]**: tiap [stepMs] buffering terus-menerus (saat
 * `playWhenReady`) naik satu anak tangga. Dipanggil dari ticker 250 ms. Waktu = jam monotonik (ms).
 */
class StallLadder(
    private val stepMs: Long = STEP_MS,
    private val endMarginMs: Long = END_MARGIN_MS,
) {
    private var since: Long = 0L
    private var stage: Int = 0

    /** Panggil saat muatan baru/berhenti. */
    fun reset() {
        since = 0L
        stage = 0
    }

    fun onTick(
        nowMs: Long,
        buffering: Boolean,
        positionMs: Long,
        durationMs: Long?,
    ): StallAction {
        if (!buffering) {
            reset()
            return StallAction.None
        }
        if (since == 0L) {
            since = nowMs
            stage = 0
            return StallAction.None
        }
        if (nowMs - since <= stepMs) return StallAction.None
        since = nowMs
        stage++
        if (durationMs != null && durationMs > 0 && positionMs >= durationMs - endMarginMs) {
            reset()
            return StallAction.Ended
        }
        return when (stage) {
            1 -> StallAction.Reopen
            2 -> StallAction.ProxyOrReopen
            else -> {
                stage = 0
                StallAction.FailNetwork
            }
        }
    }

    companion object {
        const val STEP_MS: Long = 10_000L
        const val END_MARGIN_MS: Long = 4_000L
    }
}

/**
 * Pengawas KEMAJUAN putar (melengkapi [StallLadder]). Tangga stall hanya menghitung buffering yang tidak putus; di sinyal
 * lag status pemain sering berkedip BUFFERING <-> READY, atau diam di READY tanpa bunyi, sehingga tangga selalu mulai dari
 * nol dan "loading terus" tanpa pernah pulih sampai pengguna menekan Next. Pengawas ini hanya melihat satu hal: selama
 * pengguna MAU memutar, apakah posisi lagu benar-benar maju? Tiap [windowMs] posisi harus maju minimal [minRatio] dari
 * waktu yang lewat; bila tidak, naik satu anak tangga (buka ulang -> proxy/buka ulang -> minta tautan baru). Jendela
 * sehat mereset anak tangga. Waktu = jam monotonik (ms). Dipanggil dari ticker 250 ms.
 */
class ProgressWatchdog(
    private val windowMs: Long = WINDOW_MS,
    private val minRatio: Float = MIN_RATIO,
    private val endMarginMs: Long = StallLadder.END_MARGIN_MS,
) {
    private var windowStart = 0L
    private var windowPos = 0L
    private var strikes = 0

    fun reset() {
        windowStart = 0L
        windowPos = 0L
        strikes = 0
    }

    /** Mulai jendela baru dari sekarang tanpa menghapus anak tangga (setelah tindakan pemulihan). */
    private fun restartWindow(
        nowMs: Long,
        positionMs: Long,
    ) {
        windowStart = nowMs
        windowPos = positionMs
    }

    fun onTick(
        nowMs: Long,
        wantsPlay: Boolean,
        positionMs: Long,
        durationMs: Long?,
    ): StallAction {
        if (!wantsPlay) {
            reset()
            return StallAction.None
        }
        if (windowStart == 0L) {
            restartWindow(nowMs, positionMs)
            return StallAction.None
        }
        val elapsed = nowMs - windowStart
        val moved = positionMs - windowPos
        // Seek/lompat posisi (mundur, atau maju jauh melebihi waktu yang lewat): jendela lama tidak berlaku.
        if (moved < 0L || moved > elapsed * 2 + 2_000L) {
            restartWindow(nowMs, positionMs)
            return StallAction.None
        }
        if (elapsed < windowMs) return StallAction.None
        val healthy = moved >= (elapsed * minRatio).toLong()
        restartWindow(nowMs, positionMs)
        if (healthy) {
            strikes = 0
            return StallAction.None
        }
        if (durationMs != null && durationMs > 0 && positionMs >= durationMs - endMarginMs) {
            reset()
            return StallAction.Ended
        }
        strikes++
        return when (strikes) {
            1 -> StallAction.Reopen
            2 -> StallAction.ProxyOrReopen
            else -> {
                strikes = 0
                StallAction.FailNetwork
            }
        }
    }

    companion object {
        const val WINDOW_MS: Long = 15_000L
        const val MIN_RATIO: Float = 0.25f
    }
}
