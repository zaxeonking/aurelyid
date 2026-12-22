package id.my.aurely.shared.together

fun interface MonotonicClock {
    fun nowMs(): Long
}

data class ClockSample(
    val c0: Long,
    val c1: Long,
    val s: Long,
) {
    val rttMs: Long get() = c1 - c0

    val offsetMs: Long get() = s - (c0 + rttMs / 2)

    fun isValid(maxRttMs: Long): Boolean = c1 >= c0 && rttMs <= maxRttMs
}

class TogetherClock(
    private val maxSamples: Int = DEFAULT_MAX_SAMPLES,
    private val maxRttMs: Long = DEFAULT_MAX_RTT_MS,
) {
    private val samples = ArrayDeque<ClockSample>()

    fun add(sample: ClockSample): Boolean {
        if (!sample.isValid(maxRttMs)) return false
        samples.addLast(sample)
        while (samples.size > maxSamples) samples.removeFirst()
        return true
    }

    private fun best(): ClockSample? {
        var best: ClockSample? = null
        for (sample in samples) {
            if (best == null || sample.rttMs <= best.rttMs) best = sample
        }
        return best
    }

    val isSynced: Boolean get() = samples.isNotEmpty()

    val offsetMs: Long? get() = best()?.offsetMs

    val rttMs: Long? get() = best()?.rttMs

    val isWeak: Boolean get() = (rttMs ?: 0L) > WEAK_RTT_MS

    fun serverNow(localMs: Long): Long? = offsetMs?.let { localMs + it }

    fun reset() = samples.clear()

    companion object {
        const val DEFAULT_MAX_SAMPLES: Int = 8
        const val DEFAULT_MAX_RTT_MS: Long = 5_000L

        const val WEAK_RTT_MS: Long = 2_000L

        const val INITIAL_ROUNDS: Int = 5

        const val RESYNC_INTERVAL_MS: Long = 60_000L
    }
}
