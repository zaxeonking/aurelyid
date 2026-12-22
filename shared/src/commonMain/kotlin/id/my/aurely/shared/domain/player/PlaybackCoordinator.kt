package id.my.aurely.shared.domain.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

fun interface PlaybackEffectRunner {
    fun run(
        effect: PlaybackEffect,
        state: MachineState,
    )
}

class PlaybackCoordinator(
    private val machine: PlaybackMachine,
    private val clock: id.my.aurely.shared.core.time.Clock,
    initial: MachineState = MachineState(),
    private val runner: PlaybackEffectRunner,
) {
    private var current: MachineState = initial
    private val pending = ArrayDeque<PlayerEvent>()
    private var draining = false
    private val flow = MutableStateFlow(initial.snapshot())

    val snapshot: StateFlow<PlayerSnapshot> get() = flow

    val state: MachineState get() = current

    fun dispatch(event: PlayerEvent) {
        pending.addLast(event)
        if (draining) return
        draining = true
        try {
            while (pending.isNotEmpty()) {
                val t = machine.reduce(current, pending.removeFirst(), clock.nowMs())
                current = t.state
                flow.value = current.snapshot()
                for (effect in t.effects) runner.run(effect, current)
            }
        } finally {
            draining = false
        }
    }
}
