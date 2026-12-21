package com.musicverse.app.playback

import android.media.audiofx.Equalizer
import com.musicverse.shared.equalizer.deviceLevelsMb

/**
 * Efek `android.media.audiofx.Equalizer` pada sesi audio pemutar (Fase 24.9). Pita perangkat (biasanya 5) diisi dari
 * 10 pita lewat [deviceLevelsMb]. Semua panggilan aman: perangkat/ROM tanpa efek, sesi yang sudah mati, atau
 * pemasangan ganda hanya membuat [supported] false atau efek dilepas, tidak pernah melempar ke pemanggil.
 * Panggil dari satu thread (Main).
 */
class EqualizerEngine {
    private var effect: Equalizer? = null
    private var session: Int? = null

    /** false = perangkat menolak membuat efek (layar menampilkan keterangan, lagu tetap diputar). */
    var supported: Boolean = true
        private set

    fun apply(
        sessionId: Int?,
        enabled: Boolean,
        gains: List<Double>,
    ) {
        if (!enabled || sessionId == null || sessionId == 0) {
            release()
            return
        }
        if (effect == null || session != sessionId) {
            release()
            effect =
                try {
                    Equalizer(0, sessionId).also {
                        session = sessionId
                        supported = true
                    }
                } catch (_: RuntimeException) {
                    supported = false
                    null
                } catch (_: UnsupportedOperationException) {
                    supported = false
                    null
                }
        }
        val eq = effect ?: return
        try {
            val range = eq.bandLevelRange
            val centers = (0 until eq.numberOfBands).map { eq.getCenterFreq(it.toShort()) / 1000 }
            val levels = deviceLevelsMb(gains, centers, range[0].toInt(), range[1].toInt())
            levels.forEachIndexed { i, mb -> eq.setBandLevel(i.toShort(), mb.toShort()) }
            eq.enabled = true
        } catch (_: RuntimeException) {
            release()
            supported = false
        }
    }

    fun release() {
        try {
            effect?.release()
        } catch (_: RuntimeException) {
            // efek sudah dilepas sistem
        }
        effect = null
        session = null
    }
}
