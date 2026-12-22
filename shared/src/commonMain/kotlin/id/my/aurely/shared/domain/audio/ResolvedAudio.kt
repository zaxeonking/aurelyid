package id.my.aurely.shared.domain.audio

import kotlin.jvm.JvmInline

@JvmInline
value class AudioSourceId(
    val value: String,
) {
    val isPlugin: Boolean get() = value.startsWith(PLUGIN_PREFIX)

    companion object {
        const val PLUGIN_PREFIX = "plugin:"

        fun plugin(pluginId: String): AudioSourceId = AudioSourceId("$PLUGIN_PREFIX$pluginId")
    }
}

data class DirectDownloadHandoff(
    val directUrl: String,
    val userAgent: String?,
    val videoId: String?,
) {
    override fun toString(): String = "DirectDownloadHandoff(userAgent=$userAgent, videoId=$videoId)"
}

data class ResolvedAudio(
    val streamUrl: String,
    val source: AudioSourceId?,
    val loudnessDb: Double?,
    val probedDurationSeconds: Double?,
    val manualPick: Boolean,
    val handoff: DirectDownloadHandoff?,
    val formatMime: String? = null,
    val bitrate: Int = 0,
    val sourceCodec: String? = null,
    val sourceSampleRateHz: Int? = null,
    val sourceChannels: Int? = null,
    val sourceBitDepth: Int? = null,
    val sourceQuality: String? = null,
) {
    override fun toString(): String =
        "ResolvedAudio(source=$source, loudnessDb=$loudnessDb, probedDurationSeconds=$probedDurationSeconds, " +
            "manualPick=$manualPick, hasHandoff=${handoff != null})"
}

fun ResolvedAudio.avoidKey(): AudioSourceId? = source?.takeIf { it.isPlugin }
