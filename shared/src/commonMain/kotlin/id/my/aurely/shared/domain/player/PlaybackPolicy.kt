package id.my.aurely.shared.domain.player

object PlaybackPolicy {
    const val RESOLVE_MAX_ATTEMPTS: Int = 7

    const val RESOLVE_RETRY_STEP_MS: Long = 2_000L
    const val RESOLVE_RETRY_CAP_MS: Long = 8_000L

    const val STREAM_RETRY_PER_LINK: Int = 3
    const val STREAM_RETRY_PER_TRACK: Int = 6

    const val HEALTHY_PLAY_RESET_SECONDS: Double = 30.0

    const val MISMATCH_RETRY_DELAY_MS: Long = 1_500L

    const val STREAM_RETRY_STEP_MS: Long = 1_500L

    const val LOAD_TIMEOUT_MS: Long = 30_000L

    const val BUFFERING_GRACE_MS: Long = 900L

    const val STALE_PAUSE_MS: Long = 10 * 60_000L

    const val WAIT_ONLINE_MAX_MS: Long = 10 * 60_000L

    const val DOUBLE_ENDED_WINDOW_MS: Long = 2_500L

    const val NEAR_END_SECONDS: Double = 12.0

    const val RESUME_END_MARGIN_SECONDS: Double = 3.0

    const val PREVIOUS_RESTART_SECONDS: Double = 3.0

    const val MISMATCH_RETRY_MAX: Int = 3

    const val PRELOAD_LEAD_SECONDS: Double = 20.0

    const val INTERRUPTION_GIVE_UP_MS: Long = 24 * 60 * 60_000L

    fun resolveRetryDelayMs(failures: Int): Long =
        minOf(RESOLVE_RETRY_STEP_MS * maxOf(failures, 1), RESOLVE_RETRY_CAP_MS)

    fun streamRetryDelayMs(attempt: Int): Long = STREAM_RETRY_STEP_MS * maxOf(attempt, 1)
}
