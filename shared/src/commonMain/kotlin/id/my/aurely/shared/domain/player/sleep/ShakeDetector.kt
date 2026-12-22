package id.my.aurely.shared.domain.player.sleep

import kotlin.math.sqrt

class ShakeDetector(
    private val thresholdG: Double = 2.4,
    private val windowMs: Long = 900L,
    private val cooldownMs: Long = 1500L,
) {
    private val joltTimes = ArrayList<Long>()
    private var lastShakeAt = Long.MIN_VALUE / 2

    fun onSample(
        x: Float,
        y: Float,
        z: Float,
        atMs: Long,
    ): Boolean {
        if (atMs - lastShakeAt < cooldownMs) return false
        val g = sqrt((x * x + y * y + z * z).toDouble()) / GRAVITY
        if (g < thresholdG) return false
        if (joltTimes.isNotEmpty() && atMs - joltTimes.last() < JOLT_GAP_MS) return false
        joltTimes.add(atMs)
        joltTimes.removeAll { atMs - it > windowMs }
        if (joltTimes.size >= REQUIRED_JOLTS) {
            joltTimes.clear()
            lastShakeAt = atMs
            return true
        }
        return false
    }

    fun reset() {
        joltTimes.clear()
    }

    companion object {
        const val GRAVITY = 9.80665
        const val REQUIRED_JOLTS = 3
        const val JOLT_GAP_MS = 120L
    }
}
