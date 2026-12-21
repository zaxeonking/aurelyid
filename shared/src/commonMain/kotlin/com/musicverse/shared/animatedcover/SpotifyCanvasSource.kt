package com.musicverse.shared.animatedcover

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.remote.httpStatusOf
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.sync.remote.artistMatches
import com.musicverse.shared.sync.remote.titleMatches
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * Titik akhir publik pihak ketiga yang mengembalikan Canvas Spotify per ID lagu (`canvasesList[]` dengan `trackUri`
 * dan `canvasUrl`). BUKAN milik Spotify dan tidak dijamin hidup; ganti lewat parameter `endpoint` bila mati.
 */
const val SPOTIFY_CANVAS_ENDPOINT = "https://spotify-canva.vercel.app/api/canvas"

/** Titik akhir pihak ketiga sering mati/lambat: jangan tahan sampul lain lama-lama. */
private const val TIMEOUT_MS = 4_000L

/** Selisih durasi terbesar antara lagu kita dan hasil pencarian Spotify agar dianggap lagu yang sama. */
private const val DURATION_TOLERANCE_SEC = 3
private val json = Json { ignoreUnknownKeys = true }

/** Jawaban pengambil Canvas langsung dari Spotify (API partner, sesi web pengguna). */
sealed interface DirectCanvas {
    data class Found(
        val url: String,
    ) : DirectCanvas

    /** Spotify menjawab: lagu ini tanpa Canvas. Final, titik akhir pihak ketiga TIDAK ditanyai lagi. */
    data object Missing : DirectCanvas

    /** Tak bisa bertanya (belum masuk Spotify, hash basi, jaringan): lanjut ke titik akhir pihak ketiga. */
    data object Unavailable : DirectCanvas
}

fun interface DirectCanvasFetcher {
    suspend fun fetch(trackId: String): DirectCanvas
}

/** Gagal sementara (jaringan/server): dilempar supaya repositori TIDAK me-memo "tidak ada" dan mencoba lagi nanti. */
class CanvasFetchException(
    kind: String,
) : Exception(kind)

/**
 * Canvas Spotify (klip tegak 9:16 yang berulang, bisu). Alur: ID lagu Spotify dari `spotifyUrl` bila ada, kalau tidak
 * dari [search] (judul + artis) lalu dicocokkan judul, artis, dan durasi; lalu ambil klipnya dari [endpoint].
 * Pencarian anonim, tidak memakai akun Spotify pengguna. Jalur tidak resmi: bila titik akhir mati hasilnya null/gagal
 * dan fitur diam-diam mati.
 */
class SpotifyCanvasSource(
    private val http: ApiHttp,
    private val search: suspend (query: String) -> PlaybackMetadata?,
    private val endpoint: String = SPOTIFY_CANVAS_ENDPOINT,
    /** Jalur utama (cara Auralys): tanya Spotify langsung. Null = hanya titik akhir pihak ketiga. */
    private val direct: DirectCanvasFetcher? = null,
    /** Jejak diagnosis (Logcat). */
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
                    // 400/404 = lagu ini memang tidak punya Canvas; selain itu gagal sementara.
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

/** Hanya media dari CDN Spotify (`*.scdn.co`) lewat https yang dipercaya; yang lain dibuang. */
internal fun isTrustedCanvasUrl(url: String): Boolean {
    val host = HTTPS_HOST.find(url)?.groupValues?.get(1)?.lowercase() ?: return false
    return host == "scdn.co" || host.endsWith(".scdn.co")
}

/** Ambil `canvasUrl` untuk lagu [trackId] dari isi respons; null bila bentuknya tak dikenal atau tidak dipercaya. */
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
