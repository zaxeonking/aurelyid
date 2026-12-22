package id.my.aurely.shared.domain.player.focus

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper

class AndroidAudioActivityProbe(
    context: Context,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : AudioActivityProbe {
    private val audioManager: AudioManager? =
        try {
            context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (e: RuntimeException) {
            null
        }

    private var callback: AudioManager.AudioPlaybackCallback? = null

    override fun isQuiet(): Boolean {
        val am = audioManager ?: return true
        return try {
            when {
                am.mode != AudioManager.MODE_NORMAL -> false
                am.isMusicActive -> false
                Build.VERSION.SDK_INT >= 26 && !am.activePlaybackConfigurations.isNullOrEmpty() -> false
                else -> true
            }
        } catch (e: RuntimeException) {
            true
        }
    }

    override fun startWatching(onChange: () -> Unit) {
        stopWatching()
        if (Build.VERSION.SDK_INT < 26) return
        val am = audioManager ?: return
        val cb =
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                    onChange()
                }
            }
        try {
            am.registerAudioPlaybackCallback(cb, handler)
            callback = cb
        } catch (e: RuntimeException) {
            callback = null
        }
    }

    override fun stopWatching() {
        val cb = callback ?: return
        callback = null
        try {
            audioManager?.unregisterAudioPlaybackCallback(cb)
        } catch (e: RuntimeException) {
        }
    }
}
