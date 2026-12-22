package id.my.aurely.shared.animatedcover

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.ItunesRowDto
import id.my.aurely.shared.data.remote.ItunesApi
import id.my.aurely.shared.sync.remote.artistMatches
import id.my.aurely.shared.sync.remote.titleMatches
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

private const val MAX_DURATION_DIFF_SEC = 6

private val HTTPS_HOST = Regex("^https://([^/?#:]+)")

internal fun isTrustedAppleMediaUrl(url: String): Boolean {
    val host = HTTPS_HOST.find(url)?.groupValues?.get(1)?.lowercase() ?: return false
    return host == "apple.com" || host.endsWith(".apple.com") || host == "mzstatic.com" || host.endsWith(".mzstatic.com")
}

internal fun pickAppleMusicVideo(
    rows: List<ItunesRowDto>,
    title: String,
    artist: String,
    durationSec: Int?,
): String? =
    rows
        .firstOrNull { row ->
            val url = row.previewUrl
            val name = row.trackName
            val by = row.artistName
            row.kind == "music-video" &&
                url != null && isTrustedAppleMediaUrl(url) &&
                name != null && titleMatches(title, name) &&
                by != null && artistMatches(artist, by) &&
                (
                    durationSec == null || row.trackTimeMillis == null ||
                        abs(durationSec - row.trackTimeMillis / 1000.0) <= MAX_DURATION_DIFF_SEC
                )
        }?.previewUrl

class AppleMusicVideoCoverSource(
    private val api: ItunesApi,
    private val storefronts: List<String> = listOf("us", "id"),
) : TrackCoverSource {
    override suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): AnimatedCover? {
        val term = "$artist $title".trim()
        if (term.isEmpty()) return null
        var failed = false
        for (country in storefronts) {
            when (val r = api.searchMusicVideoRows(term, country)) {
                is Outcome.Ok ->
                    pickAppleMusicVideo(r.value, title, artist, durationSec)?.let { return AnimatedCover(it, "apple-video") }
                is Outcome.Err -> {
                    if (r.error is MvError.Cancelled) throw CancellationException("dibatalkan")
                    failed = true
                }
            }
        }
        if (failed && storefronts.isNotEmpty()) throw CanvasFetchException("apple_video_http")
        return null
    }
}
