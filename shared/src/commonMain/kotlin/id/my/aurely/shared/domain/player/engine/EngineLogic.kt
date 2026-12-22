package id.my.aurely.shared.domain.player.engine

import id.my.aurely.shared.core.error.PlayerErrorCode

object EngineLogic {
    const val ERROR_PARSING_CONTAINER_UNSUPPORTED: Int = 3003
    const val ERROR_DECODING_FORMAT_UNSUPPORTED: Int = 4005

    fun mapErrorCode(code: Int): PlayerErrorCode =
        when {
            code == ERROR_PARSING_CONTAINER_UNSUPPORTED || code == ERROR_DECODING_FORMAT_UNSUPPORTED ->
                PlayerErrorCode.Unsupported
            code in 2000..2999 -> PlayerErrorCode.Network
            code in 3000..5999 -> PlayerErrorCode.Decode
            else -> PlayerErrorCode.Unknown
        }

    const val LOAD_RETRY_COUNT: Int = 12

    fun isRetryableHttpStatus(status: Int): Boolean = !(status in 400..499 && status != 408 && status != 429)

    fun isUrlRejectedStatus(status: Int): Boolean = status == 401 || status == 403 || status == 410

    fun isRejectedStatus(status: Int): Boolean = status == 401 || status == 403 || status == 404 || status == 410

    fun resumePositionMs(
        currentMs: Long,
        lastPositionMs: Long,
    ): Long {
        val cur = maxOf(0L, currentMs)
        return if (cur <= 500L && lastPositionMs > 5_000L) lastPositionMs else cur
    }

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

enum class StallAction {
    None,

    Reopen,

    ProxyOrReopen,

    FailNetwork,

    Ended,
}

class StallLadder(
    private val stepMs: Long = STEP_MS,
    private val endMarginMs: Long = END_MARGIN_MS,
) {
    private var since: Long = 0L
    private var stage: Int = 0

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
