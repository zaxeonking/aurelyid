package id.my.aurely.shared.domain.player.focus

import id.my.aurely.shared.domain.player.MachineState
import id.my.aurely.shared.domain.player.PlaybackEffect
import id.my.aurely.shared.domain.player.PlaybackEffectRunner
import id.my.aurely.shared.domain.player.PlaybackStatus

class FocusGuardedEffectRunner(
    private val delegate: PlaybackEffectRunner,
    private val focus: AudioFocusController,
) : PlaybackEffectRunner {
    override fun run(
        effect: PlaybackEffect,
        state: MachineState,
    ) {
        when (effect) {
            is PlaybackEffect.Load ->
                if (effect.autoplay && !focus.acquireForPlayback()) {
                    delegate.run(effect.copy(autoplay = false), state)
                } else {
                    delegate.run(effect, state)
                }
            PlaybackEffect.EnginePlay -> if (focus.acquireForPlayback()) delegate.run(effect, state)
            PlaybackEffect.EngineStop -> {
                delegate.run(effect, state)
                if (state.status == PlaybackStatus.Idle || state.status == PlaybackStatus.Error) focus.release()
            }
            else -> delegate.run(effect, state)
        }
    }
}
