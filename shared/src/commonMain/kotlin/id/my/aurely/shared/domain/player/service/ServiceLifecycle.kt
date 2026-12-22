package id.my.aurely.shared.domain.player.service

const val IDLE_STOP_MS: Long = 60L * 60L * 1000L

class IdleStop(
    private val limitMs: Long = IDLE_STOP_MS,
) {
    private var since: Long? = null

    val isArmed: Boolean get() = since != null

    fun update(
        nowMs: Long,
        playing: Boolean,
        waitingForInterruption: Boolean,
    ): Boolean {
        if (playing || waitingForInterruption) {
            since = null
            return false
        }
        val start = since ?: nowMs.also { since = it }
        return maxOf(0L, nowMs - start) >= limitMs
    }

    fun reset() {
        since = null
    }
}

enum class TaskRemovedAction {
    Keep,

    PauseAndStop,
}

fun taskRemovedActionOf(
    playing: Boolean,
    waitingForInterruption: Boolean,
): TaskRemovedAction =
    TaskRemovedAction.PauseAndStop

fun shouldStartService(
    hasMedia: Boolean,
    playing: Boolean,
): Boolean = hasMedia && playing
