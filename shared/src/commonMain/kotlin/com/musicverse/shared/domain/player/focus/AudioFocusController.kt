package com.musicverse.shared.domain.player.focus

import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.SystemEvent
import kotlinx.coroutines.CoroutineScope

/**
 * Pemegang fokus audio lapisan platform (Fase 12, 12.4; D12-2 = A, D11-2). ExoPlayer TIDAK memegang fokus
 * (`handleAudioFocus = false`), jadi tiga hal yang di legacy dikerjakan ExoPlayer ditulis di sini **[I]**:
 * minta/lepas fokus, ducking (`CAN_DUCK`: turunkan volume, jangan jeda), dan lanjut otomatis saat `GAIN` setelah
 * kehilangan sementara. Keputusan jeda/lanjut tetap di mesin Fase 11 lewat [SystemEvent].
 *
 * Alur:
 * - Fokus hilang (sementara maupun permanen) -> `AudioFocusLost` + [InterruptionResumer.begin] (legacy: keduanya
 *   memulai penantian). Kehilangan permanen juga melepas permintaan fokus.
 * - `GAIN` setelah hilang sementara -> `AudioFocusGained` segera (legacy: ExoPlayer melanjutkan sendiri).
 * - Setelah hilang permanen sistem tidak mengirim `GAIN`; [InterruptionResumer] menunggu app lain sepi lalu
 *   meminta fokus lagi dan mengirim `AudioFocusGained`. Bila permintaan ditolak, tetap menunggu.
 * - Minta fokus saat mulai memutar ditolak (mis. sedang panggilan) = dianggap kehilangan sementara baru.
 *
 * Threading: semua dipanggil di dispatcher pemilik coordinator (D12-5). [dispatch] = `PlaybackCoordinator::dispatch`
 * (boleh dipanggil dari dalam efek: coordinator mengantrekannya). [isInterrupted] = `state.interruption != null`.
 */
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

    /** True selama menunggu gangguan selesai. Layanan (12.6) tidak boleh `idleStop` selama ini true. */
    val isWaitingForInterruption: Boolean get() = resumer.isWaiting

    /** Setelan "Putar otomatis setelah gangguan" (bawaan nyala). Hanya mengatur penantian [InterruptionResumer]. */
    fun setAutoResumeEnabled(on: Boolean) = resumer.setEnabled(on)

    /**
     * Pastikan fokus dipegang SEBELUM mesin audio mulai berbunyi. True = boleh memutar. False = ditolak: sudah
     * dikirim `AudioFocusLost(transient = true)` dan penantian dimulai, jadi pemanggil tidak boleh menyalakan mesin.
     */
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

    /** Lepas fokus (berhenti total, galat, layanan berhenti) dan batalkan penantian. */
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
        /** Volume saat ducking; padanan pengali bawaan ExoPlayer (0,2) **[I]**: ditulis dari ingatan. */
        const val DUCK_VOLUME: Float = 0.2f
        const val FULL_VOLUME: Float = 1f
    }
}
