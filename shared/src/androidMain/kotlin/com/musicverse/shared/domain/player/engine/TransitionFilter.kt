package com.musicverse.shared.domain.player.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp

/** Filter high-pass/low-pass (2 tingkat) untuk gaya crossmix. 0 Hz = mati, suara diteruskan apa adanya. */
@UnstableApi
internal class TransitionFilter : BaseAudioProcessor() {
    @Volatile var highPassHz = 0f
    @Volatile var lowPassHz = 0f

    // Per kanal: 2 keadaan low-pass untuk tiap filter.
    private var state = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        if (state.size != channels * 4) state = FloatArray(channels * 4)
        val out = replaceOutputBuffer(inputBuffer.remaining())
        val hp = coefficient(highPassHz)
        val lp = coefficient(lowPassHz)
        var channel = 0
        while (inputBuffer.remaining() >= 2) {
            var x = inputBuffer.short.toFloat()
            val i = channel * 4
            // Keadaan selalu diikuti walau mati, supaya menyalakan filter tidak berbunyi "klik".
            for (k in 0..1) {
                state[i + k] = if (hp > 0f) state[i + k] + hp * (x - state[i + k]) else 0f
                if (hp > 0f) x -= state[i + k]
            }
            for (k in 2..3) {
                state[i + k] = if (lp > 0f) state[i + k] + lp * (x - state[i + k]) else x
                x = state[i + k]
            }
            out.putShort(x.coerceIn(-32768f, 32767f).toInt().toShort())
            channel = (channel + 1) % channels
        }
        out.flip()
    }

    override fun onFlush() {
        state.fill(0f)
    }

    private fun coefficient(hz: Float): Float =
        if (hz <= 0f) 0f else (1.0 - exp(-2.0 * PI * hz / inputAudioFormat.sampleRate)).toFloat()
}
