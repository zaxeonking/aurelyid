package id.my.aurely.shared.domain.player.service

interface WakeLockPort {
    val isHeld: Boolean

    fun acquire(timeoutMs: Long)

    fun release()
}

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

    fun holdFor(ms: Long) {
        if (ms <= 0L) return
        holdUntil = maxOf(holdUntil, elapsedMs() + ms)
        evaluate()
    }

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
        const val PLAYING_WAKE_MS = 60L * 60L * 1000L

        const val PLAYING_REFRESH_MS = 30L * 60L * 1000L
    }
}
