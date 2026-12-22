package id.my.aurely.shared.domain.player.focus

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

class AndroidAudioFocusPort(
    context: Context,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : AudioFocusPort {
    override var onChange: ((FocusChange) -> Unit)? = null

    private val audioManager: AudioManager? =
        try {
            context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (e: RuntimeException) {
            null
        }

    private val listener =
        AudioManager.OnAudioFocusChangeListener { code ->
            focusChangeFromAndroid(code)?.let { change -> onChange?.invoke(change) }
        }

    private var focusRequest: AudioFocusRequest? = null

    override fun request(): FocusResult {
        val am = audioManager ?: return FocusResult.Granted
        val code =
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    val req =
                        focusRequest ?: AudioFocusRequest
                            .Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(attributes())
                            .setOnAudioFocusChangeListener(listener, handler)
                            .build()
                    focusRequest = req
                    am.requestAudioFocus(req)
                } else {
                    requestLegacy(am)
                }
            } catch (e: RuntimeException) {
                return FocusResult.Granted
            }
        return if (code == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) FocusResult.Granted else FocusResult.Denied
    }

    override fun abandon() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                abandonLegacy(am)
            }
        } catch (e: RuntimeException) {
        }
    }

    @Suppress("DEPRECATION")
    private fun requestLegacy(am: AudioManager): Int =
        am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)

    @Suppress("DEPRECATION")
    private fun abandonLegacy(am: AudioManager) {
        am.abandonAudioFocus(listener)
    }

    private fun attributes(): AudioAttributes =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
}

internal fun focusChangeFromAndroid(code: Int): FocusChange? =
    when (code) {
        AudioManager.AUDIOFOCUS_GAIN -> FocusChange.Gain
        AudioManager.AUDIOFOCUS_LOSS -> FocusChange.Loss
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> FocusChange.LossTransient
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> FocusChange.LossTransientCanDuck
        else -> null
    }
