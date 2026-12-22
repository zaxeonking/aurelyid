package id.my.aurely.shared.domain.player.focus

import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.SystemEvent
import kotlinx.coroutines.CoroutineScope

class AudioFocusController(
    scope: CoroutineScope,
    private val port: AudioFocusPort,
    probe: AudioActivityProbe,
    private val dispatch: (PlayerEvent) -> Unit,
    private val isInterrupted: () -> Boolean,
    private val setEngineVolume: (Float) -> Unit,
    elapsedMs: () -> Long,
    private val onHoldWake: (Long) -> Unit = {},
    private val onGaveUp: () -> Unit = {},
) {
    private enum class Hold { None, Held, LostTransient }

    private var hold = Hold.None
    private var ducked = false

    private val resumer =
        InterruptionResumer(
            scope,
            elapsedMs,
            probe,
            object : InterruptionResumer.Host {
                override fun isResolved(): Boolean = !isInterrupted()

                override fun resume() = resumeFromInterruption()

                override fun holdWake(ms: Long) = onHoldWake(ms)

                override fun gaveUp() = onGaveUp()
            },
        )

    init {
        port.onChange = ::onFocusChange
    }

    val isWaitingForInterruption: Boolean get() = resumer.isWaiting

    fun setAutoResumeEnabled(on: Boolean) = resumer.setEnabled(on)

    fun acquireForPlayback(): Boolean {
        if (hold == Hold.Held) return true
        if (port.request() == FocusResult.Granted) {
            hold = Hold.Held
            unduck()
            return true
        }
        notifyLost(transient = true)
        return false
    }

    fun release() {
        hold = Hold.None
        port.abandon()
        unduck()
        resumer.end()
    }

    private fun onFocusChange(change: FocusChange) {
        when (change) {
            FocusChange.Gain -> {
                val wasLost = hold == Hold.LostTransient
                hold = Hold.Held
                unduck()
                if (wasLost) {
                    dispatch(SystemEvent.AudioFocusGained)
                    resumer.end()
                }
            }
            FocusChange.LossTransientCanDuck -> {
                if (hold == Hold.Held && !ducked) {
                    ducked = true
                    setEngineVolume(DUCK_VOLUME)
                }
            }
            FocusChange.LossTransient -> {
                hold = Hold.LostTransient
                notifyLost(transient = true)
            }
            FocusChange.Loss -> {
                hold = Hold.None
                port.abandon()
                unduck()
                notifyLost(transient = false)
            }
        }
    }

    private fun notifyLost(transient: Boolean) {
        dispatch(SystemEvent.AudioFocusLost(transient))
        resumer.begin()
    }

    private fun resumeFromInterruption() {
        if (!isInterrupted()) return
        if (port.request() == FocusResult.Granted) {
            hold = Hold.Held
            unduck()
            dispatch(SystemEvent.AudioFocusGained)
        }
    }

    private fun unduck() {
        if (ducked) {
            ducked = false
            setEngineVolume(FULL_VOLUME)
        }
    }

    companion object {
        const val DUCK_VOLUME: Float = 0.2f
        const val FULL_VOLUME: Float = 1f
    }
}
