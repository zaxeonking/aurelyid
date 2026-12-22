package id.my.aurely.shared.domain.player.lifecycle

import id.my.aurely.shared.domain.player.SystemEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val BACKGROUND_DEBOUNCE_MS: Long = 700L

class AppForegroundTracker(
    private val scope: CoroutineScope,
    private val dispatch: (SystemEvent) -> Unit,
    private val debounceMs: Long = BACKGROUND_DEBOUNCE_MS,
) {
    private var started = 0
    private var foreground = true
    private var pending: Job? = null

    val isForeground: Boolean get() = foreground

    fun activityStarted() {
        started++
        pending?.cancel()
        pending = null
        if (!foreground) {
            foreground = true
            dispatch(SystemEvent.AppForegrounded)
        }
    }

    fun activityStopped() {
        if (started > 0) started--
        if (started > 0 || !foreground || pending != null) return
        pending =
            scope.launch {
                delay(debounceMs)
                pending = null
                if (started == 0 && foreground) {
                    foreground = false
                    dispatch(SystemEvent.AppBackgrounded)
                }
            }
    }
}
