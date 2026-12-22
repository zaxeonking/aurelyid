package id.my.aurely.shared.domain.player.proxy

import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

object PlaybackBandwidthMeter {
    const val WEAK_BPS: Long = 100_000L

    const val CAUTIOUS_BPS: Long = 400_000L

    private const val WINDOW_NS: Long = 8_000_000_000L
    private const val MIN_TRANSFER_NS: Long = 1_000_000_000L
    private val FRESH = 20.seconds

    @Volatile private var accBytes: Long = 0L

    @Volatile private var accNs: Long = 0L

    @Volatile private var lastSample: TimeSource.Monotonic.ValueTimeMark? = null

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

    fun estimateBps(): Long? {
        val last = lastSample ?: return null
        if (last.elapsedNow() > FRESH) return null
        val n = accNs
        if (n < MIN_TRANSFER_NS) return null
        return accBytes * 8_000_000_000L / n
    }

    fun isWeak(): Boolean = estimateBps()?.let { it < WEAK_BPS } ?: false

    fun isCautious(): Boolean = estimateBps()?.let { it < CAUTIOUS_BPS } ?: false

    fun reset() {
        accBytes = 0L
        accNs = 0L
        lastSample = null
    }
}
