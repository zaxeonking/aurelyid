package com.musicverse.app.playback

import android.media.audiofx.LoudnessEnhancer

/**
 * Efek `android.media.audiofx.LoudnessEnhancer` pada sesi audio pemutar (volume boost). Semua panggilan aman:
 * perangkat/ROM tanpa efek, sesi yang sudah mati, atau pemasangan ganda hanya membuat [supported] false atau efek
 * dilepas, tidak pernah melempar ke pemanggil. Panggil dari satu thread (Main).
 */
class VolumeBoostEngine {
    private var effect: LoudnessEnhancer? = null
    private var session: Int? = null

    /** false = perangkat menolak membuat efek (kontrol tetap tampil dengan keterangan, lagu tetap diputar). */
    var supported: Boolean = true
        private set

    fun apply(
        sessionId: Int?,
        gainMb: Int,
    ) {
        if (gainMb <= 0 || sessionId == null || sessionId == 0) {
            release()
            return
        }
        if (effect == null || session != sessionId) {
            release()
            effect =
                try {
                    LoudnessEnhancer(sessionId).also {
                        session = sessionId
                        supported = true
                    }
                } catch (_: RuntimeException) {
                    supported = false
                    null
                }
        }
        val fx = effect ?: return
        try {
            fx.setTargetGain(gainMb)
            fx.enabled = true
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
