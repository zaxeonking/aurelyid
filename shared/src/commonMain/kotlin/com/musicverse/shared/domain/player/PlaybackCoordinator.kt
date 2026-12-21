package com.musicverse.shared.domain.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Pelaksana efek (Fase 12/15/18): engine, resolver, timer, penyimpanan. Boleh memanggil [PlaybackCoordinator.dispatch] kembali. */
fun interface PlaybackEffectRunner {
    fun run(
        effect: PlaybackEffect,
        state: MachineState,
    )
}

/**
 * SATU-SATUNYA pemilik state playback. Semua pihak (UI, notifikasi, widget, Android Auto, mesin audio, resolver,
 * timer, sistem) hanya mengirim [PlayerEvent] lewat [dispatch]; tidak ada yang menulis state langsung.
 *
 * Kontrak threading: [dispatch] dipanggil dari SATU dispatcher/thread (pemilik = Fase 12/15). Panggilan bersarang
 * (efek yang langsung mengirim event) diantrekan dan diproses berurutan setelah event berjalan selesai, jadi urutan
 * event = urutan masuk dan [PlaybackEffectRunner] tidak pernah berjalan di tengah transisi.
 */
class PlaybackCoordinator(
    private val machine: PlaybackMachine,
    private val clock: com.musicverse.shared.core.time.Clock,
    initial: MachineState = MachineState(),
    private val runner: PlaybackEffectRunner,
) {
    private var current: MachineState = initial
    private val pending = ArrayDeque<PlayerEvent>()
    private var draining = false
    private val flow = MutableStateFlow(initial.snapshot())

    /** Yang dibaca UI. */
    val snapshot: StateFlow<PlayerSnapshot> get() = flow

    /** State penuh (untuk tes dan penyimpanan sesi). */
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
