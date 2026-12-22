package id.my.aurely.shared.domain.player.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager

class NoisyOutputWatcher(
    context: Context,
    private val onNoisy: () -> Unit,
) {
    private val appContext: Context = context.applicationContext
    private var receiver: BroadcastReceiver? = null

    val isStarted: Boolean get() = receiver != null

    fun start() {
        if (receiver != null) return
        val r =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) {
                    if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onNoisy()
                }
            }
        appContext.registerReceiver(r, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        receiver = r
    }

    fun stop() {
        val r = receiver ?: return
        receiver = null
        try {
            appContext.unregisterReceiver(r)
        } catch (e: IllegalArgumentException) {
        }
    }
}
