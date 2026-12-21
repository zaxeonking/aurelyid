package com.musicverse.shared.domain.source

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.player.engine.AudioResolution
import com.musicverse.shared.domain.player.engine.AudioSourceResolver
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.isLocalTrackUrl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Padanan `playbackError()` legacy: alasan resolve -> kode galat pemutar. Null untuk [ResolveOutcome.Ok]. */
fun ResolveOutcome.toPlayerError(): PlayerErrorCode? =
    when (this) {
        ResolveOutcome.Ok -> null
        ResolveOutcome.Timeout -> PlayerErrorCode.Timeout
        ResolveOutcome.Failed -> PlayerErrorCode.Network
        ResolveOutcome.Rejected -> PlayerErrorCode.ClipOnly
        ResolveOutcome.NoMatch -> PlayerErrorCode.NoAudio
    }

/**
 * Resolver audio yang dipakai mesin pemutar (menggantikan `UnavailableAudioSourceResolver`). Urutan sama dengan
 * `resolvePlaybackInfo` legacy: lagu lokal -> berkas unduhan -> pencarian penyedia. Pembatalan merambat apa adanya.
 */
class TrackAudioResolver(
    private val matcher: SourceMatcher,
    private val stored: StoredAudioLookup,
    /** Parsing respons penyedia dan penilaian kandidat berat: jangan di thread utama (animasi loading macet). */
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
        // Lagu lokal tidak pernah dicari di internet; berkasnya hilang = tidak ada audio.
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
