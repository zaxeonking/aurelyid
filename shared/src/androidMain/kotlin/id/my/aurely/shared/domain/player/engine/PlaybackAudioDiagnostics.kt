package id.my.aurely.shared.domain.player.engine

import androidx.media3.common.Format
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackAudioFormat(
    val sampleMimeType: String? = null,
    val codecs: String? = null,
    val sampleRateHz: Int = Format.NO_VALUE,
    val channelCount: Int = Format.NO_VALUE,
    val pcmEncoding: Int = Format.NO_VALUE,
)

object PlaybackAudioDiagnostics {
    private val mutable = MutableStateFlow(PlaybackAudioFormat())
    val format = mutable.asStateFlow()

    internal fun update(value: PlaybackAudioFormat) { mutable.value = value }
    internal fun clear() { mutable.value = PlaybackAudioFormat() }
}
