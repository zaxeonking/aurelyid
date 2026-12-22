package id.my.aurely.shared.domain.source

import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.track.Track

interface SourcePlugin {
    val id: String

    val displayName: String

    fun supports(wanted: WantedTrack): Boolean = true

    suspend fun search(query: String): List<SourceHit>

    suspend fun streams(hitId: String): List<StreamSource>

    val isYoutube: Boolean get() = id == "ytmusic" || id == "ytvideo"
}

fun interface AudioProbe {
    suspend fun probeDurationSeconds(
        url: String,
        timeoutMs: Long,
    ): Double?
}

fun interface PlayableUrlPreparer {
    suspend fun prepare(stream: StreamSource): String
}

interface AliasProvider {
    fun peek(wanted: WantedTrack): List<TrackAlias>

    suspend fun fetch(wanted: WantedTrack): List<TrackAlias>

    object None : AliasProvider {
        override fun peek(wanted: WantedTrack): List<TrackAlias> = emptyList()

        override suspend fun fetch(wanted: WantedTrack): List<TrackAlias> = emptyList()
    }
}

fun interface ManualPinLookup {
    suspend fun pinFor(wanted: WantedTrack): ManualPick?
}

enum class NetworkTier { Good, Medium, Poor }

fun interface NetworkTierProvider {
    fun tier(): NetworkTier
}

interface StoredAudioLookup {
    suspend fun local(track: Track): ResolvedAudio?

    suspend fun downloaded(track: Track): ResolvedAudio?
}

sealed interface ResolveEvent {
    data class CacheHit(
        val pluginId: String?,
    ) : ResolveEvent

    data class Searched(
        val pluginId: String,
        val queryIndex: Int,
        val hits: Int,
    ) : ResolveEvent

    data class Candidate(
        val pluginId: String,
        val score: Double,
    ) : ResolveEvent

    data class StreamRejected(
        val pluginId: String,
        val reason: StreamRejection,
    ) : ResolveEvent

    data class PluginFailed(
        val pluginId: String,
        val errorKind: String,
    ) : ResolveEvent

    data class Accepted(
        val pluginId: String,
        val score: Double,
        val probedSeconds: Double,
    ) : ResolveEvent

    data class Finished(
        val outcome: ResolveOutcome,
        val elapsedMs: Long,
    ) : ResolveEvent
}

enum class StreamRejection { Unreadable, Clip, DurationMismatch, Strict }

fun interface ResolveObserver {
    fun onEvent(event: ResolveEvent)

    companion object {
        val None = ResolveObserver { }
    }
}
