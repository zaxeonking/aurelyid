package id.my.aurely.shared.domain.player.sleep

import id.my.aurely.shared.core.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil

val SLEEP_OPTIONS_MINUTES: List<Int> = listOf(15, 30, 45, 60)

const val SLEEP_CUSTOM_MIN: Int = 1
const val SLEEP_CUSTOM_MAX: Int = 720

const val SLEEP_FADE_MS: Long = 30_000L

sealed interface SleepTimerEvent {
    data class Started(
        val minutes: Int?,
        val trackEndsInMs: Long? = null,
    ) : SleepTimerEvent

    data class Extended(
        val minutes: Int,
    ) : SleepTimerEvent

    data object Fired : SleepTimerEvent

    data object Cancelled : SleepTimerEvent
}

const val SLEEP_SHAKE_EXTEND_MIN: Int = 15

sealed interface SleepMinutesInput {
    data class Valid(
        val minutes: Int,
    ) : SleepMinutesInput

    data object Invalid : SleepMinutesInput
}

fun parseSleepMinutes(text: String): SleepMinutesInput {
    val minutes = text.trim().toIntOrNull() ?: return SleepMinutesInput.Invalid
    return if (minutes in SLEEP_CUSTOM_MIN..SLEEP_CUSTOM_MAX) SleepMinutesInput.Valid(minutes) else SleepMinutesInput.Invalid
}

fun sleepRemainingSeconds(
    endsAtMs: Long?,
    nowMs: Long,
): Int? {
    if (endsAtMs == null) return null
    return ceil((endsAtMs - nowMs) / 1000.0).toInt().coerceAtLeast(0)
}

sealed interface SleepLabel {
    data class Remaining(
        val seconds: Int,
    ) : SleepLabel

    data object TrackEnd : SleepLabel

    data object Idle : SleepLabel
}

fun sleepLabel(
    endsAtMs: Long?,
    atTrackEnd: Boolean,
    nowMs: Long,
): SleepLabel {
    val remaining = sleepRemainingSeconds(endsAtMs, nowMs)
    return when {
        remaining != null -> SleepLabel.Remaining(remaining)
        atTrackEnd -> SleepLabel.TrackEnd
        else -> SleepLabel.Idle
    }
}

class SleepTimerController(
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val pause: () -> Unit,
    private val startFade: (durationMs: Long) -> Unit,
    private val cancelFade: () -> Unit,
    private val setStopAfterTrack: (Boolean) -> Unit,
    private val onEvent: (SleepTimerEvent) -> Unit = {},
    private val trackRemainingMs: () -> Long? = { null },
) {
    private val mutableEndsAt = MutableStateFlow<Long?>(null)

    val endsAtMs: StateFlow<Long?> get() = mutableEndsAt

    private var job: Job? = null

    private var atTrackEnd = false

    fun startMinutes(minutes: Int) {
        atTrackEnd = false
        setStopAfterTrack(false)
        arm(clock.nowMs() + minutes * 60_000L)
        onEvent(SleepTimerEvent.Started(minutes))
    }

    fun startAtTrackEnd() {
        disarm()
        atTrackEnd = true
        setStopAfterTrack(true)
        onEvent(SleepTimerEvent.Started(null, trackRemainingMs()?.coerceAtLeast(0L)))
    }

    fun cancel() {
        atTrackEnd = false
        disarm()
        setStopAfterTrack(false)
        onEvent(SleepTimerEvent.Cancelled)
    }

    fun trackEndReached() {
        if (!atTrackEnd) return
        atTrackEnd = false
        onEvent(SleepTimerEvent.Fired)
    }

    fun trackEndAbandoned() {
        if (!atTrackEnd) return
        atTrackEnd = false
        onEvent(SleepTimerEvent.Cancelled)
    }

    fun extend(minutes: Int): Boolean {
        val endsAt = mutableEndsAt.value ?: return false
        val now = clock.nowMs()
        val newEnd = minOf(maxOf(endsAt, now) + minutes * 60_000L, now + SLEEP_CUSTOM_MAX * 60_000L)
        arm(newEnd)
        onEvent(SleepTimerEvent.Extended(minutes))
        return true
    }

    private fun disarm() {
        job?.cancel()
        job = null
        mutableEndsAt.value = null
        cancelFade()
    }

    private fun arm(endsAt: Long) {
        job?.cancel()
        cancelFade()
        mutableEndsAt.value = endsAt
        job =
            scope.launch {
                val untilFade = endsAt - clock.nowMs() - SLEEP_FADE_MS
                if (untilFade > 0) delay(untilFade)
                val left = endsAt - clock.nowMs()
                if (left > 0) {
                    startFade(left)
                    delay(left)
                }
                fire()
            }
    }

    private fun fire() {
        pause()
        cancelFade()
        job = null
        mutableEndsAt.value = null
        onEvent(SleepTimerEvent.Fired)
    }
}
