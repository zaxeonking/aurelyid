package com.musicverse.shared.domain.player.focus

import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackEffect
import com.musicverse.shared.domain.player.PlaybackEffectRunner
import com.musicverse.shared.domain.player.PlaybackStatus

/**
 * Pembungkus [PlaybackEffectRunner] (Fase 12, 12.4): memastikan fokus audio dipegang SEBELUM efek yang
 * menyalakan mesin diteruskan, dan melepasnya saat berhenti total. Pilihan desain **[I]** (D12-8): lewat
 * pembungkus agar urutannya sinkron (fokus lebih dulu, baru berbunyi) dan `CoroutinePlaybackEffectRunner` serta
 * mesin Fase 11 tidak diubah.
 *
 * - `Load(autoplay = true)` dan `EnginePlay`: minta fokus. Ditolak = `Load` diteruskan dengan `autoplay = false`
 *   (audio siap, diam) dan `EnginePlay` tidak diteruskan; [AudioFocusController] sudah mengirim
 *   `AudioFocusLost(transient = true)` sehingga mesin Fase 11 menjeda dan menunggu.
 * - `EnginePause` TIDAK melepas fokus: jeda karena fokus hilang harus tetap bisa menerima `GAIN`.
 * - `EngineStop` melepas fokus hanya bila state sesudahnya `Idle` atau `Error`. `EngineStop` juga keluar saat
 *   pindah lagu (status `Resolving`); fokus dipertahankan agar tidak lepas-minta tiap pergantian lagu.
 *   Status `Ended` memegang fokus sampai berhenti/layanan berhenti ([AudioFocusController.release]).
 */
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
