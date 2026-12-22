package id.my.aurely.shared.domain.source

import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.player.engine.AudioResolution
import id.my.aurely.shared.domain.player.engine.AudioSourceResolver
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.isLocalTrackUrl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun ResolveOutcome.toPlayerError(): PlayerErrorCode? =
    when (this) {
        ResolveOutcome.Ok -> null
        ResolveOutcome.Timeout -> PlayerErrorCode.Timeout
        ResolveOutcome.Failed -> PlayerErrorCode.Network
        ResolveOutcome.Rejected -> PlayerErrorCode.ClipOnly
        ResolveOutcome.NoMatch -> PlayerErrorCode.NoAudio
    }

class TrackAudioResolver(
    private val matcher: SourceMatcher,
    private val stored: StoredAudioLookup,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AudioSourceResolver {
    override suspend fun resolve(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution = withContext(dispatcher) { resolveOffMain(track, avoid) }

    private suspend fun resolveOffMain(
        track: Track,
        avoid: Set<AudioSourceId>,
    ): AudioResolution {
        if (isLocalTrackUrl(track.externalUrl)) {
            val local = stored.local(track) ?: return AudioResolution.Failed(PlayerErrorCode.NoAudio)
            return AudioResolution.Resolved(local)
        }
        stored.downloaded(track)?.let { return AudioResolution.Resolved(it) }
        val result = matcher.resolve(track.toWanted(), ResolveOptions(avoid = avoid))
        result.match?.let { return AudioResolution.Resolved(it.audio) }
        return AudioResolution.Failed(result.outcome.toPlayerError() ?: PlayerErrorCode.ResolveFailed)
    }
}
