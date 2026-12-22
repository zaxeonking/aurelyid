package id.my.aurely.shared.data.dto

import id.my.aurely.shared.search.CatalogItem
import id.my.aurely.shared.search.CatalogKind
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.floor
import kotlin.math.max

data class YoutubeHitDto(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Long?,
    val cover: String,
    val videoType: String? = null,
)

data class YoutubeStreamDto(
    val url: String,
    val bitrate: Long,
    val mime: String,
    val userAgent: String,
    val expiresAtMs: Long?,
    val loudnessDb: Double?,
) {
    override fun toString(): String =
        "YoutubeStreamDto(bitrate=$bitrate, mime=$mime, expiresAtMs=$expiresAtMs, loudnessDb=$loudnessDb)"
}

data class YoutubeVideoStreamDto(
    val url: String,
    val width: Int,
    val height: Int,
    val mime: String,
    val userAgent: String,
    val expiresAtMs: Long?,
    val lowerSteps: List<YoutubeVideoStreamDto> = emptyList(),
) {
    override fun toString(): String = "YoutubeVideoStreamDto(${width}x$height, mime=$mime, expiresAtMs=$expiresAtMs)"
}

const val VIDEO_STEP_DOWN_MIN_HEIGHT = 360

fun YoutubeVideoStreamDto.withLowerSteps(all: List<YoutubeVideoStreamDto>): YoutubeVideoStreamDto {
    val lower =
        all
            .filter { it.height < height && it.height >= VIDEO_STEP_DOWN_MIN_HEIGHT }
            .sortedWith(compareByDescending<YoutubeVideoStreamDto> { it.height }.thenByDescending { it.mime.contains("avc1") })
            .distinctBy { it.height }
            .map { it.copy(lowerSteps = emptyList()) }
    return copy(lowerSteps = lower)
}

data class YoutubeLyricsTextDto(
    val synced: String?,
    val plain: String?,
)

object YoutubeParseError {
    const val PLAYER_PREFIX = "player_"
    const val PLAYER_UNKNOWN = "player_unknown"
}

private fun JsonElement?.path(vararg keys: String): JsonElement? {
    var node: JsonElement? = this
    for (key in keys) node = node.asObjectOrNull()?.get(key)
    return node
}

private fun JsonElement?.orElse(other: () -> JsonElement?): JsonElement? =
    if (this == null || this is JsonNull) other() else this

private fun JsonElement?.at(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

internal fun JsonElement?.jsNumber(): Double {
    if (this == null) return Double.NaN
    if (this is JsonNull) return 0.0
    val primitive = this as? JsonPrimitive ?: return Double.NaN
    if (!primitive.isString) {
        primitive.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
        return primitive.content.toDoubleOrNull() ?: Double.NaN
    }
    val text = primitive.content.trimJs()
    return when {
        text.isEmpty() -> 0.0
        text == "Infinity" || text == "+Infinity" -> Double.POSITIVE_INFINITY
        text == "-Infinity" -> Double.NEGATIVE_INFINITY
        NUMBER_TEXT.matches(text) -> text.toDoubleOrNull() ?: Double.NaN
        else -> Double.NaN
    }
}

private val NUMBER_TEXT = Regex("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")

private fun Double.isFiniteNumber(): Boolean = !isNaN() && !isInfinite()

private val CLOCK = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})")

internal fun parseClockSeconds(text: String): Long? {
    val match = CLOCK.matchEntire(text.trimJs()) ?: return null
    val hoursText = match.groupValues[1]
    val hours = if (hoursText.isEmpty()) 0L else hoursText.toLongOrNull() ?: return null
    val minutes = match.groupValues[2].toLong()
    val seconds = match.groupValues[3].toLong()
    return hours * 3600 + minutes * 60 + seconds
}

private fun collectRenderers(
    node: JsonElement?,
    key: String,
    out: MutableList<JsonElement>,
) {
    when (node) {
        is JsonArray -> for (child in node) collectRenderers(child, key, out)
        is JsonObject -> {
            val renderer = node[key]
            if (renderer != null && renderer.isJsTruthy()) {
                out.add(renderer)
            } else {
                for (child in node.values) collectRenderers(child, key, out)
            }
        }
        else -> Unit
    }
}

private const val MAX_HITS = 8

private fun joinRuns(runs: JsonElement?): String =
    (runs as? JsonArray).orEmpty().joinToString("") { run -> run.asObjectOrNull()?.get("text").idTextOrNull() ?: "" }

private fun lastThumbnailUrl(thumbnails: JsonElement?): String =
    ((thumbnails as? JsonArray)?.lastOrNull()).asObjectOrNull()?.get("url").stringOrNull() ?: ""

private fun musicHit(renderer: JsonElement): YoutubeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val id =
        r.path("playlistItemData", "videoId").orElse {
            r.path(
                "overlay",
                "musicItemThumbnailOverlayRenderer",
                "content",
                "musicPlayButtonRenderer",
                "playNavigationEndpoint",
                "watchEndpoint",
                "videoId",
            )
        }.stringOrNull()
    if (id.isNullOrEmpty()) return null
    val columns = r["flexColumns"]
    val title =
        joinRuns(columns.at(0).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs")).trimJs()
    if (title.isEmpty()) return null
    val segments =
        joinRuns(columns.at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
            .split(" • ")
            .map { it.trimJs() }
            .filter { it.isNotEmpty() }
            .toMutableList()
    val durationSec = segments.lastOrNull()?.let { parseClockSeconds(it) }
    if (durationSec != null) segments.removeAt(segments.lastIndex)
    if (segments.firstOrNull() == "Song" || segments.firstOrNull() == "Video") segments.removeAt(0)
    val videoType =
        r.path(
            "overlay",
            "musicItemThumbnailOverlayRenderer",
            "content",
            "musicPlayButtonRenderer",
            "playNavigationEndpoint",
            "watchEndpoint",
            "watchEndpointMusicSupportedConfigs",
            "watchEndpointMusicConfig",
            "musicVideoType",
        ).stringOrNull()?.takeIf { it.isNotEmpty() }
    return YoutubeHitDto(
        id = id,
        title = title,
        artist = segments.getOrNull(0) ?: "",
        album = segments.getOrNull(1) ?: "",
        durationSec = durationSec,
        cover = lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")),
        videoType = videoType,
    )
}

fun parseYoutubeMusicHits(body: JsonElement?): List<YoutubeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { musicHit(it) }.take(MAX_HITS)
}

private fun textOf(node: JsonElement?): String {
    val obj = node.asObjectOrNull() ?: return ""
    obj["simpleText"].stringOrNull()?.let { return it }
    val runs = obj["runs"] as? JsonArray ?: return ""
    return runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").idTextOrNull() ?: "" }
}

private const val JS_SPACE =
    "[\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
private val TOPIC_SUFFIX = Regex("$JS_SPACE+-$JS_SPACE+Topic\\z", RegexOption.IGNORE_CASE)
private val VEVO_SUFFIX = Regex("VEVO\\z", RegexOption.IGNORE_CASE)

private fun cleanChannel(name: String): String =
    name.replace(TOPIC_SUFFIX, "").replace(VEVO_SUFFIX, "").trimJs()

private fun videoHit(renderer: JsonElement): YoutubeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val id = r["videoId"].stringOrNull()
    if (id.isNullOrEmpty()) return null
    val title = textOf(r["title"]).trimJs()
    if (title.isEmpty()) return null
    val durationSec = parseClockSeconds(textOf(r["lengthText"])) ?: return null
    val owner = textOf(r["ownerText"]).ifEmpty { textOf(r["shortBylineText"]) }
    return YoutubeHitDto(
        id = id,
        title = title,
        artist = cleanChannel(owner),
        album = "",
        durationSec = durationSec,
        cover = lastThumbnailUrl(r.path("thumbnail", "thumbnails")),
    )
}

fun parseYoutubeVideoHits(body: JsonElement?): List<YoutubeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "videoRenderer", renderers)
    return renderers.mapNotNull { videoHit(it) }.take(MAX_HITS)
}

private fun expireOf(url: String): Long? {
    if (!URL_WITH_SCHEME.containsMatchIn(url)) return null
    val query = url.substringBefore('#').substringAfter('?', "")
    if (query.isEmpty()) return null
    val raw =
        query.split('&').firstNotNullOfOrNull { pair ->
            if (pair.substringBefore('=') == "expire") pair.substringAfter('=', "") else null
        } ?: return null
    if (!DIGITS.matches(raw)) return null
    val seconds = raw.toDoubleOrNull() ?: return null
    return if (seconds > 0.0 && seconds.isFiniteNumber()) (seconds * 1000).toLong() else null
}

private val URL_WITH_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private val DIGITS = Regex("[0-9]+")

fun parseYoutubePlayerStreams(
    body: JsonElement?,
    userAgent: String,
): Outcome<List<YoutubeStreamDto>, MvError.BadResponse> {
    val status = body.path("playabilityStatus", "status").stringOrNull()
    if (status != "OK") {
        val known = status != null && STATUS_TEXT.matches(status)
        val detail = if (known) YoutubeParseError.PLAYER_PREFIX + status else YoutubeParseError.PLAYER_UNKNOWN
        return Outcome.Err(MvError.BadResponse(detail))
    }
    val streamingData = body.path("streamingData")
    val adaptive = streamingData.path("adaptiveFormats") as? JsonArray
    val muxed = streamingData.path("formats") as? JsonArray
    val formats = adaptive.orEmpty() + muxed.orEmpty()
    val configLoud = body.path("playerConfig", "audioConfig", "loudnessDb").jsNumber()
    val streams =
        formats.mapNotNull { format ->
            val f = format.asObjectOrNull() ?: return@mapNotNull null
            val mime = f["mimeType"].idTextOrNull() ?: ""
            val url = f["url"].stringOrNull()
            if (!mime.startsWith("audio/") || url == null) return@mapNotNull null
            val formatLoud = f["loudnessDb"].jsNumber()
            val bitrate = f["bitrate"].jsNumber()
            YoutubeStreamDto(
                url = url,
                bitrate = if (bitrate.isFiniteNumber() && bitrate != 0.0) bitrate.toLong() else 0L,
                mime = mime,
                userAgent = userAgent,
                expiresAtMs = expireOf(url),
                loudnessDb =
                    when {
                        configLoud.isFiniteNumber() -> configLoud
                        formatLoud.isFiniteNumber() -> formatLoud
                        else -> null
                    },
            )
        }
    return Outcome.Ok(
        streams.sortedWith(
            compareByDescending<YoutubeStreamDto> { it.mime.contains("mp4") }.thenByDescending { it.bitrate },
        ),
    )
}

const val VIDEO_COVER_MAX_HEIGHT = 480

fun parseYoutubePlayerVideoStreams(
    body: JsonElement?,
    userAgent: String,
): Outcome<List<YoutubeVideoStreamDto>, MvError.BadResponse> {
    val status = body.path("playabilityStatus", "status").stringOrNull()
    if (status != "OK") {
        val known = status != null && STATUS_TEXT.matches(status)
        val detail = if (known) YoutubeParseError.PLAYER_PREFIX + status else YoutubeParseError.PLAYER_UNKNOWN
        return Outcome.Err(MvError.BadResponse(detail))
    }
    val streamingData = body.path("streamingData")
    val formats =
        (streamingData.path("adaptiveFormats") as? JsonArray).orEmpty() + (streamingData.path("formats") as? JsonArray).orEmpty()
    val streams =
        formats.mapNotNull { format ->
            val f = format.asObjectOrNull() ?: return@mapNotNull null
            val mime = f["mimeType"].idTextOrNull() ?: ""
            val url = f["url"].stringOrNull()
            if (!mime.startsWith("video/mp4") || url == null) return@mapNotNull null
            val height = f["height"].jsNumber().takeIf { it.isFiniteNumber() }?.toInt() ?: return@mapNotNull null
            val width = f["width"].jsNumber().takeIf { it.isFiniteNumber() }?.toInt() ?: return@mapNotNull null
            if (width <= 0 || height <= 0) return@mapNotNull null
            YoutubeVideoStreamDto(url, width, height, mime, userAgent, expireOf(url))
        }
    val ordered =
        streams.sortedWith(
            compareBy<YoutubeVideoStreamDto> { if (it.height <= VIDEO_COVER_MAX_HEIGHT) -it.height else 100_000 + it.height }
                .thenByDescending { it.mime.contains("avc1") },
        )
    return Outcome.Ok(ordered)
}

private val STATUS_TEXT = Regex("[A-Z_]{1,40}")

fun parseYoutubeVisitorData(text: String): String? {
    var body = text
    if (body.startsWith(")]}'")) body = body.substring(4).trimJs()
    val element =
        when (val parsed = parseJsonText(body)) {
            is Outcome.Ok -> parsed.value
            is Outcome.Err -> return null
        }
    return element.at(0).at(2).at(0).at(0).at(13).stringOrNull()?.takeIf { it.isNotEmpty() }
}

private val BROWSE_ID = Regex("\"browseId\":\"(MPLYt[^\"]+)\"")

fun parseYoutubeLyricsBrowseId(next: JsonElement?): String? =
    next?.let { BROWSE_ID.find(it.toString())?.groupValues?.get(1) }

private const val MAX_DEPTH = 40

private fun findKey(
    node: JsonElement?,
    key: String,
    depth: Int = 0,
): JsonElement? {
    if (depth > MAX_DEPTH) return null
    when (node) {
        is JsonArray ->
            for (child in node) {
                findKey(child, key, depth + 1)?.let { return it }
            }
        is JsonObject -> {
            node[key]?.let { return it }
            for (child in node.values) {
                findKey(child, key, depth + 1)?.let { return it }
            }
        }
        else -> Unit
    }
    return null
}

fun parseYoutubePlainLyrics(browse: JsonElement?): String? {
    val shelf = findKey(browse, "musicDescriptionShelfRenderer")
    val runs = shelf.path("description", "runs") as? JsonArray ?: return null
    val text = runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").stringOrNull() ?: "" }
    return if (text.trimJs().isEmpty()) null else text.replace("\r\n", "\n").trimJs()
}

private const val MANTISSA_BITS = 52
private const val EXPONENT_BIAS = 1075
private const val MAX_SHIFT = 62

private fun toFixed2(x: Double): String {
    val bits = x.toRawBits()
    val rawExponent = ((bits ushr MANTISSA_BITS) and 0x7FF).toInt()
    val fraction = bits and ((1L shl MANTISSA_BITS) - 1)
    val mantissa = if (rawExponent == 0) fraction else fraction or (1L shl MANTISSA_BITS)
    val shift = EXPONENT_BIAS - maxOf(rawExponent, 1)
    val scaled = mantissa * 100
    val hundredths =
        when {
            mantissa == 0L -> 0L
            shift <= 0 -> scaled shl -shift
            shift > MAX_SHIFT -> 0L
            else -> (scaled + (1L shl (shift - 1))) ushr shift
        }
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun lrcStamp(ms: Double): String {
    val total = max(0.0, ms) / 1000
    val minutes = floor(total / 60)
    val seconds = total - minutes * 60
    return "[${minutes.toLong().toString().padStart(2, '0')}:${toFixed2(seconds).padStart(5, '0')}]"
}

private const val MIN_TIMED_LINES = 3

fun parseYoutubeTimedLyricsToLrc(browse: JsonElement?): String? {
    val data = findKey(browse, "timedLyricsData") as? JsonArray ?: return null
    val rows = mutableListOf<String>()
    for (raw in data) {
        val item = raw.asObjectOrNull() ?: continue
        val line = item["lyricLine"].stringOrNull()?.collapseJsWhitespace()?.trimJs() ?: continue
        val start = item["cueRange"].path("startTimeMilliseconds").jsNumber()
        if (!start.isFiniteNumber()) continue
        rows.add("${lrcStamp(start)}$line")
    }
    return if (rows.size >= MIN_TIMED_LINES) rows.joinToString("\n") else null
}

data class YoutubePodcastShowDto(
    val browseId: String,
    val title: String,
    val author: String,
    val cover: String,
)

data class YoutubePodcastEpisodeDto(
    val videoId: String,
    val title: String,
    val durationSec: Long?,
    val cover: String,
)

private const val MAX_PODCAST_SHOWS = 20
private const val MAX_PODCAST_EPISODES = 1500

private fun podcastBrowseId(r: JsonObject): String? =
    r.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
        ?: r.path("title", "runs").at(0).path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
        ?: r
            .path("flexColumns")
            .at(0)
            .path("musicResponsiveListItemFlexColumnRenderer", "text", "runs")
            .at(0)
            .path("navigationEndpoint", "browseEndpoint", "browseId")
            .stringOrNull()

private fun rendererTitle(r: JsonObject): String =
    joinRuns(r.path("title", "runs")).ifBlank {
        joinRuns(r.path("flexColumns").at(0).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
    }.trimJs()

private fun rendererCover(r: JsonObject): String =
    lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
        .ifEmpty { lastThumbnailUrl(r.path("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail", "thumbnails")) }
        .ifEmpty { lastThumbnailUrl(r.path("thumbnail", "thumbnails")) }

private fun podcastShow(renderer: JsonElement): YoutubePodcastShowDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val browseId = podcastBrowseId(r) ?: return null
    if (!browseId.startsWith("MPSP")) return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    val subtitle =
        joinRuns(r.path("subtitle", "runs")).ifBlank {
            joinRuns(r.path("flexColumns").at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"))
        }
    val author =
        subtitle
            .split(" • ")
            .map { it.trimJs() }
            .firstOrNull { it.isNotEmpty() && !it.equals("Podcast", ignoreCase = true) && !it.equals("Show", ignoreCase = true) }
            ?: ""
    return YoutubePodcastShowDto(browseId, title, author, rendererCover(r))
}

fun parseYoutubePodcastShows(body: JsonElement?): List<YoutubePodcastShowDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    collectRenderers(body, "musicTwoRowItemRenderer", renderers)
    return renderers.mapNotNull { podcastShow(it) }.distinctBy { it.browseId }.take(MAX_PODCAST_SHOWS)
}

private fun firstVideoId(node: JsonElement?): String? =
    when (node) {
        is JsonObject -> {
            node["videoId"].stringOrNull()?.takeIf { it.isNotEmpty() }
                ?: node.values.firstNotNullOfOrNull { firstVideoId(it) }
        }
        is JsonArray -> node.firstNotNullOfOrNull { firstVideoId(it) }
        else -> null
    }

private val HUMAN_DURATION = Regex("(?:(\\d+)\\s*hr?s?)?\\s*(?:(\\d+)\\s*min?s?)?", RegexOption.IGNORE_CASE)

private fun parseHumanDurationSeconds(text: String): Long? {
    val t = text.trimJs()
    if (t.isEmpty() || !t.any { it.isDigit() }) return null
    val m = HUMAN_DURATION.matchEntire(t) ?: return null
    val h = m.groupValues[1].toLongOrNull() ?: 0L
    val min = m.groupValues[2].toLongOrNull() ?: 0L
    val total = h * 3600 + min * 60
    return if (total > 0) total else null
}

private fun collectTexts(
    node: JsonElement?,
    out: MutableList<String>,
) {
    when (node) {
        is JsonObject -> {
            node["text"].stringOrNull()?.let { out.add(it) }
            node["simpleText"].stringOrNull()?.let { out.add(it) }
            for (child in node.values) collectTexts(child, out)
        }
        is JsonArray -> for (child in node) collectTexts(child, out)
        else -> Unit
    }
}

private fun episodeDuration(r: JsonObject): Long? {
    val texts = mutableListOf<String>()
    collectTexts(r.path("fixedColumns"), texts)
    collectTexts(r.path("playbackProgress"), texts)
    collectTexts(r.path("subtitle"), texts)
    collectTexts(r.path("secondTitle"), texts)
    collectTexts(r.path("secondSubtitle"), texts)
    collectTexts(r.path("secondarySubtitle"), texts)
    for (t in texts) parseClockSeconds(t)?.let { return it }
    for (t in texts) parseHumanDurationSeconds(t)?.let { return it }
    return null
}

private fun podcastEpisode(renderer: JsonElement): YoutubePodcastEpisodeDto? {
    val r = renderer.asObjectOrNull() ?: return null
    val videoId = firstVideoId(r) ?: return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    return YoutubePodcastEpisodeDto(videoId, title, episodeDuration(r), rendererCover(r))
}

fun parseYoutubePodcastEpisodes(body: JsonElement?): List<YoutubePodcastEpisodeDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicMultiRowListItemRenderer", renderers)
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    collectRenderers(body, "musicTwoRowItemRenderer", renderers)
    return renderers.mapNotNull { podcastEpisode(it) }.distinctBy { it.videoId }.take(MAX_PODCAST_EPISODES)
}

fun parseYoutubeContinuationToken(body: JsonElement?): String? =
    findKey(body, "nextContinuationData").path("continuation").stringOrNull()?.takeIf { it.isNotEmpty() }
        ?: findKey(body, "continuationCommand").path("token").stringOrNull()?.takeIf { it.isNotEmpty() }

data class YoutubePodcastEpisodeHitDto(
    val videoId: String,
    val title: String,
    val durationSec: Long?,
    val cover: String,
    val showName: String,
)

private const val MAX_PODCAST_EPISODE_HITS = 20

private val EPISODE_SUBTITLE_LABELS = setOf("episode", "episodes", "podcast", "show")

private val EPISODE_DATE =
    Regex(
        "(?i)^(?:today|yesterday|just now|\\d+\\s+(?:second|minute|hour|day|week|month|year)s?\\s+ago|" +
            "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+\\d{1,2}(?:,\\s*\\d{4})?|" +
            "\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4})$",
    )

private fun episodeVideoId(r: JsonObject): String? =
    findKey(r, "watchEndpoint").path("videoId").stringOrNull()?.takeIf { it.isNotEmpty() } ?: firstVideoId(r)

private fun episodeSubtitleRuns(r: JsonObject): JsonArray? =
    listOf(
        r.path("subtitle", "runs"),
        r.path("flexColumns").at(1).path("musicResponsiveListItemFlexColumnRenderer", "text", "runs"),
        r.path("secondTitle", "runs"),
        r.path("secondSubtitle", "runs"),
    ).firstNotNullOfOrNull { it as? JsonArray }

private fun isEpisodeNoise(text: String): Boolean =
    text.isEmpty() ||
        text == "•" ||
        text == "|" ||
        text.lowercase() in EPISODE_SUBTITLE_LABELS ||
        EPISODE_DATE.matches(text) ||
        parseClockSeconds(text) != null ||
        parseHumanDurationSeconds(text) != null

private fun episodeShowName(r: JsonObject): String {
    val runs = episodeSubtitleRuns(r)?.mapNotNull { it.asObjectOrNull() } ?: return ""
    val linked =
        runs
            .firstOrNull { run ->
                run.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()?.startsWith("MPSP") == true
            }?.get("text")
            .stringOrNull()
            ?.trimJs()
            ?.takeIf { it.isNotEmpty() }
    if (linked != null) return linked
    return runs.map { it["text"].stringOrNull()?.trimJs().orEmpty() }.firstOrNull { !isEpisodeNoise(it) } ?: ""
}

private fun podcastEpisodeHit(renderer: JsonElement): YoutubePodcastEpisodeHitDto? {
    val r = renderer.asObjectOrNull() ?: return null
    if (podcastBrowseId(r)?.startsWith("MPSP") == true) return null
    val videoId = episodeVideoId(r) ?: return null
    val title = rendererTitle(r)
    if (title.isEmpty()) return null
    return YoutubePodcastEpisodeHitDto(videoId, title, episodeDuration(r), rendererCover(r), episodeShowName(r))
}

fun parseYoutubePodcastEpisodeHits(body: JsonElement?): List<YoutubePodcastEpisodeHitDto> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicMultiRowListItemRenderer", renderers)
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { podcastEpisodeHit(it) }.distinctBy { it.videoId }.take(MAX_PODCAST_EPISODE_HITS)
}

fun parseYoutubeCatalog(body: JsonElement?, kind: CatalogKind): List<CatalogItem> {
    val renderers = mutableListOf<JsonElement>()
    collectRenderers(body, "musicResponsiveListItemRenderer", renderers)
    return renderers.mapNotNull { node ->
        val r = node.asObjectOrNull() ?: return@mapNotNull null
        val id =
            if (kind == CatalogKind.Video) {
                r.path("playlistItemData", "videoId").stringOrNull()
            } else {
                r.path("navigationEndpoint", "browseEndpoint", "browseId").stringOrNull()
            }
        val columns = (r["flexColumns"] as? JsonArray).orEmpty().map {
            textOf(it.asObjectOrNull()?.path("musicResponsiveListItemFlexColumnRenderer", "text"))
        }
        val title = columns.firstOrNull().orEmpty()
        if (id.isNullOrEmpty() || title.isBlank()) return@mapNotNull null
        val cover = lastThumbnailUrl(r.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
        CatalogItem(id, title, columns.getOrNull(1).orEmpty(), cover.ifBlank { null })
    }.distinctBy { it.id }
}
