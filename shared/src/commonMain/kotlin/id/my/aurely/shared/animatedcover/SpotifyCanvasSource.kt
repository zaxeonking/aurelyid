package id.my.aurely.shared.animatedcover

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.data.remote.httpStatusOf
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.sync.remote.artistMatches
import id.my.aurely.shared.sync.remote.titleMatches
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

const val SPOTIFY_CANVAS_ENDPOINT = "https://spotify-canva.vercel.app/api/canvas"

private const val TIMEOUT_MS = 4_000L

private const val DURATION_TOLERANCE_SEC = 3
private val json = Json { ignoreUnknownKeys = true }

sealed interface DirectCanvas {
    data class Found(
        val url: String,
    ) : DirectCanvas

    data object Missing : DirectCanvas

    data object Unavailable : DirectCanvas
}

fun interface DirectCanvasFetcher {
    suspend fun fetch(trackId: String): DirectCanvas
}

class CanvasFetchException(
    kind: String,
) : Exception(kind)

class SpotifyCanvasSource(
    private val http: ApiHttp,
    private val search: suspend (query: String) -> PlaybackMetadata?,
    private val endpoint: String = SPOTIFY_CANVAS_ENDPOINT,
    private val direct: DirectCanvasFetcher? = null,
    private val trace: (String) -> Unit = {},
) : TrackCoverSource {
    override suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): AnimatedCover? {
        val id =
            trackId(title, artist, durationSec, spotifyUrl) ?: run {
                trace("canvas: Spotify track ID not found")
                return null
            }
        when (val d = direct?.fetch(id)) {
            is DirectCanvas.Found -> {
                if (isTrustedCanvasUrl(d.url)) return AnimatedCover(d.url, "spotify")
                trace("canvas: direct URL rejected")
            }
            DirectCanvas.Missing -> {
                trace("canvas: track has no canvas")
                return null
            }
            DirectCanvas.Unavailable -> trace("canvas: direct route unavailable; trying fallback")
            null -> Unit
        }
        val body =
            when (val r = http.getText("$endpoint?trackId=${encodeUriComponent(id)}", TIMEOUT_MS)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> {
                    if (r.error == MvError.Cancelled) throw CancellationException("cancelled")
                    if (httpStatusOf(r.error) in setOf(400, 404)) {
                        trace("canvas: fallback has no canvas")
                        return null
                    }
                    trace("canvas: fallback request failed")
                    throw CanvasFetchException("canvas_http")
                }
            }
        val url =
            parseCanvasUrl(body, id) ?: run {
                trace("canvas: fallback response invalid")
                return null
            }
        return AnimatedCover(url, "spotify")
    }

    private suspend fun trackId(
        title: String,
        artist: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): String? {
        spotifyUrl?.let(::extractSpotifyTrackId)?.let { return it }
        val meta = search("$title $artist") ?: return null
        if (!titleMatches(title, meta.title) || !artistMatches(artist, meta.artistText)) return null
        val found = meta.durationSeconds
        if (durationSec != null && found != null && abs(durationSec - found) > DURATION_TOLERANCE_SEC) return null
        return meta.spotifyUrl?.let(::extractSpotifyTrackId)
    }
}

private val SPOTIFY_ID = Regex("[A-Za-z0-9]{22}")
private val HTTPS_HOST = Regex("^https://([^/?#:]+)")

internal fun isTrustedCanvasUrl(url: String): Boolean {
    val host = HTTPS_HOST.find(url)?.groupValues?.get(1)?.lowercase() ?: return false
    return host == "scdn.co" || host.endsWith(".scdn.co")
}

internal fun parseCanvasUrl(
    body: String,
    trackId: String,
): String? {
    if (!SPOTIFY_ID.matches(trackId) || body.length > 256 * 1024) return null
    val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
    val list = (root["canvasesList"] as? JsonArray) ?: return null
    return list
        .mapNotNull { it as? JsonObject }
        .firstOrNull { row ->
            row["trackUri"]?.jsonPrimitive?.contentOrNull == "spotify:track:$trackId" &&
                row["canvasUrl"]?.jsonPrimitive?.contentOrNull?.let(::isTrustedCanvasUrl) == true
        }?.get("canvasUrl")
        ?.jsonPrimitive
        ?.contentOrNull
}
