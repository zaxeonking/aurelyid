package id.my.aurely.shared.sync.remote

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.sync.RemoteTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

fun firstTrackCover(tracks: List<RemoteTrack>): String? = tracks.firstNotNullOfOrNull { it.track.coverUrl?.takeIf { c -> c.isNotBlank() } }

data class EmbedCovers(
    val playlistCover: String?,
    val trackCovers: Map<String, String>,
)

fun parseEmbedCovers(html: String): EmbedCovers? {
    val marker = html.indexOf("__NEXT_DATA__")
    if (marker < 0) return null
    val open = html.lastIndexOf("<script", marker)
    if (open < 0) return null
    val tagEnd = html.indexOf('>', open)
    if (tagEnd < 0) return null
    val close = html.indexOf("</script>", tagEnd + 1)
    if (close < 0) return null
    val root = parseJsonOrNull(html.substring(tagEnd + 1, close).trim()) ?: return null
    val entity = root.at("props", "pageProps", "state", "data", "entity") ?: return null
    val items = entity.at("trackList").arr().orEmpty()
    val perTrack = LinkedHashMap<String, String>()
    for (item in items) {
        val id =
            item.at("uri").str()?.substringAfterLast(':')?.takeIf { it.isNotEmpty() }
                ?: item.at("id").str()
                ?: continue
        val cover =
            pickEmbedImage(item.at("album", "images").arr())
                ?: pickEmbedImage(item.at("visualIdentity", "image").arr())
                ?: continue
        perTrack.putIfAbsent(id, cover)
    }
    val playlist =
        pickEmbedImage(entity.at("coverArt", "sources").arr())
            ?: pickEmbedImage(entity.at("images").arr())
            ?: pickEmbedImage(entity.at("visualIdentity", "image").arr())
            ?: perTrack.values.firstOrNull()
    if (playlist == null && perTrack.isEmpty()) return null
    return EmbedCovers(playlist?.let { tidyCoverUrl(it) }, perTrack.mapValues { tidyCoverUrl(it.value) ?: it.value })
}

private fun pickEmbedImage(sources: JsonArray?): String? {
    val list =
        sources.orEmpty().mapNotNull { s ->
            val url = s.at("url").str()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            url to widthOf(s)
        }
    if (list.isEmpty()) return null
    val sized = list.filter { it.second > 0 }
    if (sized.isEmpty()) return list.first().first
    val ok = sized.filter { it.second <= 640 }
    return (ok.maxByOrNull { it.second } ?: sized.minByOrNull { it.second })?.first
}

private fun widthOf(s: JsonElement): Int {
    for (key in listOf("width", "maxWidth", "maxHeight", "height")) {
        val v = (s.at(key) as? JsonPrimitive)?.content?.toIntOrNull()
        if (v != null && v > 0) return v
    }
    return 0
}

class SpotifyEmbedCovers(
    private val http: ApiHttp,
) {
    suspend fun playlist(id: String): EmbedCovers? {
        if (id.isBlank() || !id.all { it.isLetterOrDigit() }) return null
        val html =
            (
                http.getText(
                    "https://open.spotify.com/embed/playlist/$id",
                    TIMEOUT_MS,
                    mapOf("User-Agent" to DESKTOP_UA, "Accept" to "text/html", "Referer" to "https://open.spotify.com/"),
                ) as? Outcome.Ok
            )?.value ?: return null
        return parseEmbedCovers(html)
    }

    private companion object {
        const val TIMEOUT_MS = 6_000L
        const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}

class SpotifyOembedCovers(
    private val http: ApiHttp,
) {
    suspend fun trackCover(trackId: String): String? {
        if (trackId.isBlank() || !trackId.all { it.isLetterOrDigit() }) return null
        val body =
            (
                http.getText(
                    "https://open.spotify.com/oembed?url=spotify:track:$trackId",
                    TIMEOUT_MS,
                    mapOf("Accept" to "application/json"),
                ) as? Outcome.Ok
            )?.value ?: return null
        val url = parseJsonOrNull(body).at("thumbnail_url").str()?.takeIf { it.startsWith("http") } ?: return null
        return tidyCoverUrl(url) ?: url
    }

    suspend fun trackCovers(
        trackIds: List<String>,
        maxLookups: Int = 200,
    ): Map<String, String> {
        val gate = Semaphore(4)
        return coroutineScope {
            trackIds
                .distinct()
                .take(maxLookups)
                .map { id -> async { gate.withPermit { trackCover(id)?.let { id to it } } } }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 6_000L
    }
}

suspend fun fillTrackCovers(
    tracks: List<RemoteTrack>,
    embed: EmbedCovers?,
    resolver: CoverFallbackResolver?,
    maxLookups: Int = 60,
): List<RemoteTrack> {
    if (tracks.none { it.track.coverUrl.isNullOrBlank() }) return tracks
    val step1 =
        tracks.map { rt ->
            if (!rt.track.coverUrl.isNullOrBlank()) {
                rt
            } else {
                val hit = embed?.trackCovers?.get(rt.providerId)
                if (hit == null) rt else rt.copy(track = rt.track.copy(coverUrl = hit))
            }
        }
    if (resolver == null) return step1
    val missing = step1.indices.filter { step1[it].track.coverUrl.isNullOrBlank() }.take(maxLookups)
    if (missing.isEmpty()) return step1
    val gate = Semaphore(4)
    val found =
        coroutineScope {
            missing
                .map { i ->
                    async {
                        gate.withPermit {
                            val t = step1[i].track
                            i to resolver.resolve(t.title, t.artistText)
                        }
                    }
                }.awaitAll()
        }
    val out = step1.toMutableList()
    for ((i, url) in found) {
        val clean = tidyCoverUrl(url) ?: continue
        out[i] = out[i].copy(track = out[i].track.copy(coverUrl = clean))
    }
    return out
}
