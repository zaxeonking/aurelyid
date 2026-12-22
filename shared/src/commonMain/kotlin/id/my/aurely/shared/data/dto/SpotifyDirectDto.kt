package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.math.floor

data class SpotifyAccessToken(
    val token: String,
    val expiresAtS: Long?,
) {
    override fun toString(): String = "SpotifyAccessToken(expiresAtS=$expiresAtS)"
}

data class SpotifyCollectionInfo(
    val title: String,
    val author: String?,
    val cover: String,
)

data class SpotifyTrackMetaDto(
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val year: Int?,
    val cover: String,
    val spotifyUrl: String,
)

data class PartnerPageDto(
    val tracks: List<SpotifyTrackDto>,
    val itemCount: Int,
    val nextOffset: Int?,
    val declaredTotal: Int?,
    val info: SpotifyCollectionInfo?,
)

data class ApiTrackPageDto(
    val tracks: List<SpotifyTrackDto>,
    val itemCount: Int,
    val next: String?,
)

private const val SPOTIFY_TRACK_URL = "https://open.spotify.com/track/"

private fun JsonElement?.at(vararg path: Any): JsonElement? {
    var node: JsonElement? = this
    for (key in path) {
        node =
            when {
                key is Int && node is JsonArray -> node.getOrNull(key)
                key is String && node is JsonObject -> node[key]
                else -> return null
            }
    }
    return node
}

private fun JsonElement?.nonBlank(): String? = stringOrNull()?.takeIf { it.trimJs().isNotEmpty() }

private fun JsonElement?.finite(): Double? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

private fun artistNames(
    list: JsonElement?,
    read: (JsonElement) -> String?,
): List<String> = (list as? JsonArray)?.mapNotNull { read(it) } ?: emptyList()

fun formatSpotifyDurationMs(ms: Double?): String {
    if (ms == null || ms <= 0.0) return ""
    val total = floor(ms / 1000.0 + 0.5).toLong()
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

fun splitArtistsSubtitle(subtitle: String): List<String> =
    subtitle.replace('\u00a0', ',').split(',').map { it.trimJs() }.filter { it.isNotEmpty() }

private fun uriToId(uri: String?): String? = uri?.substringAfterLast(':')?.ifEmpty { null }

private fun toTrack(
    title: String?,
    artists: List<String>,
    album: String?,
    cover: String?,
    durationMs: Double?,
    id: String?,
): SpotifyTrackDto? {
    val clean = title?.trimJs()
    if (clean.isNullOrEmpty() || id == null) return null
    return SpotifyTrackDto(
        cover = cover ?: "",
        title = clean,
        artists = artists.joinToString(", "),
        album = album ?: "",
        duration = formatSpotifyDurationMs(durationMs),
        url = SPOTIFY_TRACK_URL + id,
    )
}

fun extractNextData(html: String): JsonElement? {
    val marker = html.indexOf("__NEXT_DATA__")
    if (marker < 0) return null
    val open = html.lastIndexOf("<script", marker)
    if (open < 0) return null
    val tagEnd = html.indexOf('>', open)
    if (tagEnd < 0) return null
    val close = html.indexOf("</script>", tagEnd + 1)
    if (close < 0) return null
    return when (val parsed = parseJsonText(html.substring(tagEnd + 1, close).trimJs())) {
        is Outcome.Ok -> parsed.value.takeIf { it !is JsonNull }
        is Outcome.Err -> null
    }
}

private fun findDeep(
    root: JsonElement,
    keys: List<String>,
    pick: (JsonElement?) -> Any?,
): Any? {
    val stack = mutableListOf(root)
    while (stack.isNotEmpty()) {
        when (val node = stack.removeAt(stack.lastIndex)) {
            is JsonArray -> stack.addAll(node)
            is JsonObject -> {
                for (key in keys) pick(node[key])?.let { return it }
                stack.addAll(node.values)
            }
            else -> Unit
        }
    }
    return null
}

private val RAW_TOKEN = Regex("\"accessToken\"\\s*:\\s*\"([^\"]+)\"")
private val RAW_EXPIRY = Regex("\"accessTokenExpirationTimestampMs\"\\s*:\\s*(\\d+)")

private fun msToSeconds(ms: Double): Long = floor(ms / 1000.0).toLong()

fun tokenFromEmbedHtml(html: String): SpotifyAccessToken? {
    val data = extractNextData(html)
    if (data != null) {
        val token =
            findDeep(data, listOf("accessToken", "access_token")) { it.nonBlankText() } as? String ?: return null
        val expiry =
            findDeep(data, listOf("accessTokenExpirationTimestampMs")) { it.jsonNumberOrNull() } as? Double
        return SpotifyAccessToken(token, expiry?.let { msToSeconds(it) })
    }
    val raw = RAW_TOKEN.find(html) ?: return null
    val exp = RAW_EXPIRY.find(html)
    return SpotifyAccessToken(
        raw.groupValues[1].trimJs(),
        exp?.let { msToSeconds(it.groupValues[1].toDouble()) },
    )
}

private fun JsonElement?.nonBlankText(): String? = stringOrNull()?.takeIf { it.isNotEmpty() }

private fun JsonElement?.jsonNumberOrNull(): Double? = numberOrNull()

object SpotifyEmbedParseError {
    const val UNREADABLE = "embed_unreadable"
    const val NO_ENTITY = "embed_no_entity"
}

fun entityFromEmbedHtml(html: String): Outcome<JsonObject, MvError.BadResponse> {
    val data =
        extractNextData(html) ?: return Outcome.Err(MvError.BadResponse(SpotifyEmbedParseError.UNREADABLE))
    val entity =
        data.at("props", "pageProps", "state", "data", "entity") as? JsonObject
            ?: return Outcome.Err(MvError.BadResponse(SpotifyEmbedParseError.NO_ENTITY))
    return Outcome.Ok(entity)
}

fun infoFromEntity(entity: JsonObject): SpotifyCollectionInfo =
    SpotifyCollectionInfo(
        title = entity["name"].nonBlank() ?: entity["title"].nonBlank() ?: "",
        author = entity.at("owner", "display_name").nonBlank() ?: entity["subtitle"].nonBlank(),
        cover =
            entity.at("images", 0, "url").nonBlank()
                ?: entity.at("coverArt", "sources", 0, "url").nonBlank()
                ?: "",
    )

fun tracksFromEntity(entity: JsonObject): List<SpotifyTrackDto> =
    (entity["trackList"] as? JsonArray)?.mapNotNull { parseEmbedTrack(it) } ?: emptyList()

fun parseEmbedTrack(item: JsonElement): SpotifyTrackDto? {
    val obj = item as? JsonObject ?: return null
    val artists =
        if (obj["artists"] is JsonArray) {
            artistNames(obj["artists"]) { it.at("name").nonBlank() }
        } else {
            splitArtistsSubtitle(obj["subtitle"].nonBlank() ?: "")
        }
    return toTrack(
        title = obj["name"].nonBlank() ?: obj["title"].nonBlank(),
        artists = artists,
        album = obj.at("album", "name").nonBlank(),
        cover =
            obj.at("album", "images", 0, "url").nonBlank()
                ?: obj.at("album", "coverArt", "sources", 0, "url").nonBlank()
                ?: obj.at("visualIdentity", "image", 0, "url").nonBlank()
                ?: obj.at("coverArt", "sources", 0, "url").nonBlank()
                ?: obj.at("images", 0, "url").nonBlank(),
        durationMs = obj["duration_ms"].finite() ?: obj["duration"].finite(),
        id = obj["id"].nonBlank() ?: uriToId(obj["uri"].nonBlank()),
    )
}

fun parseApiTrack(track: JsonElement?): SpotifyTrackDto? {
    val obj = track as? JsonObject ?: return null
    if (obj["is_local"].isJsonTrue()) return null
    return toTrack(
        title = obj["name"].nonBlank(),
        artists = artistNames(obj["artists"]) { it.at("name").nonBlank() },
        album = obj.at("album", "name").nonBlank(),
        cover = obj.at("album", "images", 0, "url").nonBlank(),
        durationMs = obj["duration_ms"].finite(),
        id = obj["id"].nonBlank(),
    )
}

fun parseApiTrackPage(data: JsonElement): ApiTrackPageDto {
    val items = data.at("items") as? JsonArray
    if (items == null || items.isEmpty()) return ApiTrackPageDto(emptyList(), 0, null)
    return ApiTrackPageDto(
        tracks = items.mapNotNull { parseApiTrack(it.at("track")) },
        itemCount = items.size,
        next = data.at("next").nonBlank(),
    )
}

fun parseApiPlaylistInfo(data: JsonElement): SpotifyCollectionInfo =
    SpotifyCollectionInfo(
        title = data.at("name").nonBlank() ?: "",
        author = data.at("owner", "display_name").nonBlank(),
        cover = data.at("images", 0, "url").nonBlank() ?: "",
    )

private fun yearOf(date: String?): Int? {
    val head = date?.take(4) ?: return null
    if (head.length != 4 || !head.all { it in '0'..'9' }) return null
    return head.toInt().takeIf { it > 1000 }
}

fun trackMetaFromApi(track: JsonElement?): SpotifyTrackMetaDto? {
    val obj = track as? JsonObject ?: return null
    val id = obj["id"].nonBlank() ?: return null
    val title = obj["name"].nonBlank()?.trimJs() ?: return null
    return SpotifyTrackMetaDto(
        title = title,
        artist = artistNames(obj["artists"]) { it.at("name").nonBlank() }.joinToString(", "),
        album = obj.at("album", "name").nonBlank() ?: "",
        duration = formatSpotifyDurationMs(obj["duration_ms"].finite()),
        year = yearOf(obj.at("album", "release_date").nonBlank()),
        cover = obj.at("album", "images", 0, "url").nonBlank() ?: "",
        spotifyUrl = SPOTIFY_TRACK_URL + id,
    )
}

fun parseApiSearchTracks(data: JsonElement): List<SpotifyTrackMetaDto>? {
    val items = data.at("tracks", "items") as? JsonArray ?: return null
    return items.mapNotNull { trackMetaFromApi(it) }
}

fun trackMetaFromEntity(
    entity: JsonObject,
    fallbackId: String,
): SpotifyTrackMetaDto? {
    val title = (entity["name"].nonBlank() ?: entity["title"].nonBlank())?.trimJs()
    if (title.isNullOrEmpty()) return null
    val artists =
        if (entity["artists"] is JsonArray) {
            artistNames(entity["artists"]) { it.at("name").nonBlank() }
        } else {
            splitArtistsSubtitle(entity["subtitle"].nonBlank() ?: "")
        }
    val id = entity["id"].nonBlank() ?: uriToId(entity["uri"].nonBlank()) ?: fallbackId
    return SpotifyTrackMetaDto(
        title = title,
        artist = artists.joinToString(", "),
        album = entity.at("album", "name").nonBlank() ?: "",
        duration = formatSpotifyDurationMs(entity["duration"].finite() ?: entity["duration_ms"].finite()),
        year =
            yearOf(
                entity.at("releaseDate", "isoString").nonBlank() ?: entity.at("album", "release_date").nonBlank(),
            ),
        cover =
            entity.at("visualIdentity", "image", 0, "url").nonBlank()
                ?: entity.at("coverArt", "sources", 0, "url").nonBlank()
                ?: entity.at("album", "images", 0, "url").nonBlank()
                ?: "",
        spotifyUrl = SPOTIFY_TRACK_URL + id,
    )
}

fun parsePartnerTrack(
    t: JsonElement?,
    requireId: Boolean = false,
): SpotifyTrackDto? {
    val obj = t as? JsonObject ?: return null
    val id = obj["id"].nonBlank() ?: uriToId(obj["uri"].nonBlank())
    if (requireId && id == null) return null
    return toTrack(
        title = obj["name"].nonBlank(),
        artists =
            artistNames(obj.at("artists", "items")) {
                it.at("profile", "name").nonBlank() ?: it.at("name").nonBlank()
            },
        album = obj.at("albumOfTrack", "name").nonBlank(),
        cover = obj.at("albumOfTrack", "coverArt", "sources", 0, "url").nonBlank(),
        durationMs =
            obj.at("duration", "totalMilliseconds").finite()
                ?: obj.at("trackDuration", "totalMilliseconds").finite(),
        id = id,
    )
}

fun parsePartnerItem(item: JsonElement): SpotifyTrackDto? {
    val itemV2 = item.at("itemV2") as? JsonObject ?: return null
    val data = itemV2["data"] as? JsonObject ?: return null
    val union: JsonElement? =
        when {
            itemV2["__typename"].stringOrNull() == "TrackResponseWrapper" &&
                data["__typename"].stringOrNull() == "Track" -> data
            data["__typename"].stringOrNull() == "TrackResponseWrapper" -> data["trackUnion"]
            else -> return null
        }
    return parsePartnerTrack(union)
}

fun parsePartnerPage(data: JsonElement): PartnerPageDto? {
    val playlist = data.at("data", "playlistV2")
    val content = playlist.at("content") as? JsonObject ?: return null
    val items = (content["items"] as? JsonArray) ?: JsonArray(emptyList())
    val title = playlist.at("name").nonBlank()
    return PartnerPageDto(
        tracks = items.mapNotNull { parsePartnerItem(it) },
        itemCount = items.size,
        nextOffset = content.at("pagingInfo", "nextOffset").finite()?.toInt(),
        declaredTotal = content["totalCount"].finite()?.toInt(),
        info =
            title?.let {
                SpotifyCollectionInfo(
                    title = it,
                    author = playlist.at("ownerV2", "data", "name").nonBlank(),
                    cover = playlist.at("images", "items", 0, "sources", 0, "url").nonBlank() ?: "",
                )
            },
    )
}

fun parsePartnerLegacyPage(data: JsonElement): ApiTrackPageDto {
    val items = data.at("data", "playlistV2", "content", "items") as? JsonArray
    if (items == null || items.isEmpty()) return ApiTrackPageDto(emptyList(), 0, null)
    return ApiTrackPageDto(
        tracks = items.mapNotNull { parsePartnerTrack(it.at("itemV2", "data"), requireId = true) },
        itemCount = items.size,
        next = null,
    )
}
