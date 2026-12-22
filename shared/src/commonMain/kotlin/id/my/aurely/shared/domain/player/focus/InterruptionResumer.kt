package id.my.aurely.shared.domain.player.focus

import id.my.aurely.shared.domain.player.PlaybackPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object InterruptionTiming {
    const val QUIET_MS: Long = 2_000L

    const val NO_SIGNAL_MS: Long = 8_000L

    const val POLL_MS: Long = 3_000L

    const val QUICK_CHECK_MS: Long = 1_000L

    const val WAKE_HOLD_MS: Long = QUIET_MS + 2_000L

    const val GIVE_UP_MS: Long = PlaybackPolicy.INTERRUPTION_GIVE_UP_MS
}

internal data class WaitState(
    val since: Long,
    val quietSince: Long? = null,
    val sawBusy: Boolean = false,
)

internal sealed interface InterruptionVerdict {
    data object Resolved : InterruptionVerdict

    data object GiveUp : InterruptionVerdict

    data class Continue(
        val next: WaitState,
        val resume: Boolean,
        val holdWakeMs: Long?,
        val nextCheckMs: Long,
    ) : InterruptionVerdict
}

internal fun evaluateInterruption(
    wait: WaitState,
    now: Long,
    quiet: Boolean,
    resolved: Boolean,
): InterruptionVerdict {
    if (resolved) return InterruptionVerdict.Resolved
    if (now - wait.since > InterruptionTiming.GIVE_UP_MS) return InterruptionVerdict.GiveUp
    var sawBusy = wait.sawBusy
    var quietSince = wait.quietSince
    if (!quiet) {
        sawBusy = true
        quietSince = null
    } else if (quietSince == null) {
        quietSince = now
    }
    val quietLongEnough = quietSince != null && now - quietSince >= InterruptionTiming.QUIET_MS
    val noSignalLongEnough = !sawBusy && now - wait.since >= InterruptionTiming.NO_SIGNAL_MS
    val ready = quiet && ((sawBusy && quietLongEnough) || noSignalLongEnough)
    if (ready) quietSince = now
    return InterruptionVerdict.Continue(
        next = WaitState(wait.since, quietSince, sawBusy),
        resume = ready,
        holdWakeMs = if (quiet && !ready) InterruptionTiming.WAKE_HOLD_MS else null,
        nextCheckMs = if (quiet && !ready) InterruptionTiming.QUICK_CHECK_MS else InterruptionTiming.POLL_MS,
    )
}

class InterruptionResumer(
    private val scope: CoroutineScope,
    private val elapsedMs: () -> Long,
    private val probe: AudioActivityProbe,
    private val host: Host,
) {
    interface Host {
        fun isResolved(): Boolean

        fun resume()

        fun holdWake(ms: Long)

        fun gaveUp()
    }

    var isWaiting: Boolean = false
        private set

    private var enabled = true
    private var wait = WaitState(since = 0L)
    private var pokes = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    fun setEnabled(on: Boolean) {
        enabled = on
        if (!on) end()
    }

    fun begin() {
        if (!enabled || isWaiting) return
        isWaiting = true
        wait = WaitState(since = elapsedMs())
        val channel = Channel<Unit>(Channel.CONFLATED)
        pokes = channel
        probe.startWatching { poke() }
        job = scope.launch { loop(channel) }
    }

    fun end() {
        if (!isWaiting) return
        isWaiting = false
        job?.cancel()
        job = null
        probe.stopWatching()
    }

    private fun poke() {
        if (isWaiting) pokes.trySend(Unit)
    }

    private suspend fun loop(channel: Channel<Unit>) {
        var delayMs = InterruptionTiming.QUICK_CHECK_MS
        while (isWaiting) {
            withTimeoutOrNull(delayMs) { channel.receive() }
            if (!isWaiting) return
            when (val v = evaluateInterruption(wait, elapsedMs(), probe.isQuiet(), host.isResolved())) {
                InterruptionVerdict.Resolved -> {
                    end()
                    return
                }
                InterruptionVerdict.GiveUp -> {
                    end()
                    host.gaveUp()
                    return
                }
                is InterruptionVerdict.Continue -> {
                    wait = v.next
                    if (v.resume) {
                        host.resume()
                        if (host.isResolved()) {
                            end()
                            return
                        }
                    }
                    v.holdWakeMs?.let { host.holdWake(it) }
                    delayMs = v.nextCheckMs
                }
            }
        }
    }
}
