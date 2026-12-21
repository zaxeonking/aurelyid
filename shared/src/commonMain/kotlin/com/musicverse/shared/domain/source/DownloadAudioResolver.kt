package com.musicverse.shared.domain.source

import com.musicverse.shared.domain.download.run.DownloadSourceRequest
import com.musicverse.shared.domain.download.run.DownloadSourceResolver
import com.musicverse.shared.domain.download.run.DownloadSourceResult
import com.musicverse.shared.domain.download.run.ResolvedDownloadSource
import com.musicverse.shared.domain.download.run.SourceFailureKind

/**
 * Penyelesai sumber unduhan (menggantikan `UnavailableDownloadResolver`): `fetchPlaybackInfo` legacy dengan
 * `strict: true` (pin manual tetap dihormati oleh [SourceMatcher]). Pemeriksaan ketat artis/versi/durasi dan
 * anggaran waktu 35 dtk ada di matcher. Hasil membawa URL ASLI sumber (bukan proxy lokal) dan User-Agent-nya.
 *
 * Pemetaan gagal: Rejected -> [SourceFailureKind.ClipOnly] (putaran baru, maks. 5), NoMatch -> NoAudio,
 * Timeout/Failed -> Transient. Sumber pihak ketiga ([DownloadSourceRequest.thirdPartyFallback]) tidak dipakai
 * (D18-4).
 */
class DownloadAudioResolver(
    private val matcher: SourceMatcher,
) : DownloadSourceResolver {
    override suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult {
        val result =
            matcher.resolve(
                request.track.toWanted(),
                ResolveOptions(strict = true, quality = request.quality.toSourceQuality(), avoid = request.avoid),
            )
        val match = result.match
        if (match != null) {
            val audio = match.audio
            val handoff = audio.handoff
            return DownloadSourceResult.Found(
                ResolvedDownloadSource(
                    url = handoff?.directUrl ?: audio.streamUrl,
                    userAgent = handoff?.userAgent,
                    source = audio.source,
                    remoteSeconds = audio.probedDurationSeconds,
                    coverUrl = match.coverUrl.takeIf { it.isNotEmpty() },
                    manual = audio.manualPick,
                ),
            )
        }
        return when (result.outcome) {
            ResolveOutcome.Rejected ->
                DownloadSourceResult.Failed(SourceFailureKind.ClipOnly, "Only a preview clip or a different song was found.")
            ResolveOutcome.NoMatch ->
                DownloadSourceResult.Failed(SourceFailureKind.NoAudio, "This song was not found in the audio source.")
            else ->
                DownloadSourceResult.Failed(SourceFailureKind.Transient, "The audio source has a problem. Try again.")
        }
    }
}

private fun com.musicverse.shared.domain.download.DownloadQuality.toSourceQuality(): DownloadQuality =
    when (this) {
        com.musicverse.shared.domain.download.DownloadQuality.High -> DownloadQuality.High
        com.musicverse.shared.domain.download.DownloadQuality.Normal -> DownloadQuality.Normal
        com.musicverse.shared.domain.download.DownloadQuality.Low -> DownloadQuality.Low
    }
