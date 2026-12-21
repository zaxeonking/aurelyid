package com.musicverse.shared.together

/**
 * Jam monoton lokal (milidetik; di Android `SystemClock.elapsedRealtime()`). BUKAN jam dinding: perubahan jam HP
 * tidak boleh merusak sinkron (catatan bagian 6). Disuntik agar bisa diuji.
 */
fun interface MonotonicClock {
    fun nowMs(): Long
}

/**
 * Satu putaran `sync`: klien kirim pada jam lokal [c0], server membalas jam servernya [s], balasan tiba pada jam lokal [c1].
 * Semua jam lokal = [MonotonicClock]; [s] = jam server (epoch ms).
 */
data class ClockSample(
    val c0: Long,
    val c1: Long,
    val s: Long,
) {
    val rttMs: Long get() = c1 - c0

    /** Selisih "jam server - jam lokal", dengan anggapan perjalanan pergi = pulang. */
    val offsetMs: Long get() = s - (c0 + rttMs / 2)

    /** Sampel yang mustahil (waktu mundur, atau RTT tak masuk akal) tidak dipakai. */
    fun isValid(maxRttMs: Long): Boolean = c1 >= c0 && rttMs <= maxRttMs
}

/**
 * Penaksir offset jam (gaya NTP). Simpan beberapa sampel terakhir, pakai yang RTT-nya TERKECIL (paling sedikit
 * terganggu antrean jaringan). Murni, TIDAK aman lintas-thread: panggil dari satu dispatcher (seperti `PlaybackCoordinator`).
 */
class TogetherClock(
    private val maxSamples: Int = DEFAULT_MAX_SAMPLES,
    private val maxRttMs: Long = DEFAULT_MAX_RTT_MS,
) {
    private val samples = ArrayDeque<ClockSample>()

    /** True bila sampel dipakai; false bila ditolak (tidak valid). */
    fun add(sample: ClockSample): Boolean {
        if (!sample.isValid(maxRttMs)) return false
        samples.addLast(sample)
        while (samples.size > maxSamples) samples.removeFirst()
        return true
    }

    /** Sampel terbaik: RTT terkecil; bila seri, yang paling baru. */
    private fun best(): ClockSample? {
        var best: ClockSample? = null
        for (sample in samples) {
            if (best == null || sample.rttMs <= best.rttMs) best = sample
        }
        return best
    }

    val isSynced: Boolean get() = samples.isNotEmpty()

    /** Offset terbaik, null sebelum ada sampel. */
    val offsetMs: Long? get() = best()?.offsetMs

    /** RTT sampel terbaik; dipakai UI untuk "Koneksi lemah". */
    val rttMs: Long? get() = best()?.rttMs

    val isWeak: Boolean get() = (rttMs ?: 0L) > WEAK_RTT_MS

    /** Jam server perkiraan untuk jam monoton lokal [localMs]; null bila belum tersinkron. */
    fun serverNow(localMs: Long): Long? = offsetMs?.let { localMs + it }

    fun reset() = samples.clear()

    companion object {
        const val DEFAULT_MAX_SAMPLES: Int = 8
        const val DEFAULT_MAX_RTT_MS: Long = 5_000L

        /** RTT di atas ini = "Koneksi lemah" (catatan bagian 10). */
        const val WEAK_RTT_MS: Long = 2_000L

        /** Jumlah putaran `sync` saat masuk room. */
        const val INITIAL_ROUNDS: Int = 5

        /** Jeda antar putaran `sync` rutin. */
        const val RESYNC_INTERVAL_MS: Long = 60_000L
    }
}
