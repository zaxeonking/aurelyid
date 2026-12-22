package id.my.aurely.app.playback

import android.media.audiofx.LoudnessEnhancer

class VolumeBoostEngine {
    private var effect: LoudnessEnhancer? = null
    private var session: Int? = null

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
        }
        effect = null
        session = null
    }
}
