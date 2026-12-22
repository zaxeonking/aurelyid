package id.my.aurely.shared.animatedcover

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.data.remote.httpStatusOf
import id.my.aurely.shared.sync.remote.artistMatches
import id.my.aurely.shared.sync.remote.titleMatches
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private const val WEB_BASE = "https://music.apple.com"
private const val API_BASE = "https://amp-api.music.apple.com"
private const val TIMEOUT_MS = 15_000L
private const val TOKEN_FALLBACK_TTL_MS = 6L * 60 * 60 * 1000
private const val TOKEN_SKEW_MS = 60_000L
private val SCRIPT = Regex("""(?:https://[^"'\s>]+)?/assets/[^"'\s>]*\.js""")
private const val MAX_SCRIPTS = 8
private val JWT = Regex("""eyJ[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+""")
private val json = Json { ignoreUnknownKeys = true }

private val APPLE_MOTION_KEYS = listOf("motionSquareVideo1x1", "motionDetailSquare", "motionTallVideo3x4", "motionDetailTall")

class AppleTokenProvider(
    private val http: ApiHttp,
    private val clock: Clock,
) {
    private val lock = Mutex()
    private var token: String? = null
    private var expiresAtMs = 0L

    suspend fun token(forceRefresh: Boolean = false): String? =
        lock.withLock {
            if (!forceRefresh && token != null && clock.nowMs() < expiresAtMs - TOKEN_SKEW_MS) return token
            val fresh = fetch()
            token = fresh?.first
            expiresAtMs = fresh?.second ?: 0L
            token
        }

    private suspend fun fetch(): Pair<String, Long>? {
        for (path in listOf("/us/browse", "/")) {
            val page = (http.getText("$WEB_BASE$path", TIMEOUT_MS) as? Outcome.Ok)?.value ?: continue
            val scripts =
                SCRIPT
                    .findAll(page)
                    .map { it.value }
                    .distinct()
                    .sortedByDescending { "/assets/index" in it }
                    .take(MAX_SCRIPTS)
            for (script in scripts) {
                val url = if (script.startsWith("https://")) script else "$WEB_BASE$script"
                val js = (http.getText(url, TIMEOUT_MS) as? Outcome.Ok)?.value ?: continue
                for (m in JWT.findAll(js)) {
                    val payload = decodePayload(m.value) ?: continue
                    if (payload["iss"]?.jsonPrimitive?.contentOrNull == null) continue
                    val exp = payload["exp"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    val expMs = if (exp != null) exp * 1000 else clock.nowMs() + TOKEN_FALLBACK_TTL_MS
                    return m.value to expMs
                }
            }
        }
        return null
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodePayload(jwt: String): JsonObject? =
        runCatching {
            val mid = jwt.split('.')[1]
            val bytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(mid)
            json.parseToJsonElement(bytes.decodeToString()).jsonObject
        }.getOrNull()
}

class AppleAnimatedCoverSource(
    private val http: ApiHttp,
    private val tokens: AppleTokenProvider,
    private val storefront: String = "us",
) : AnimatedCoverSource {
    override suspend fun find(
        title: String,
        artist: String,
        album: String,
    ): AnimatedCover? {
        val wantedAlbum = album.ifBlank { title }
        val search = "$API_BASE/v1/catalog/$storefront/search?term=${encodeUriComponent("$artist $wantedAlbum")}&types=albums&limit=5"
        val found = getJson(search) ?: return null
        val albums = found.path("results", "albums", "data") as? JsonArray ?: return null
        val id =
            albums
                .mapNotNull { it as? JsonObject }
                .firstOrNull { row ->
                    val attrs = row["attributes"] as? JsonObject
                    val name = attrs?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val by = attrs?.get("artistName")?.jsonPrimitive?.contentOrNull.orEmpty()
                    titleMatches(wantedAlbum, name) && artistMatches(artist, by)
                }?.get("id")
                ?.jsonPrimitive
                ?.contentOrNull ?: return null
        val detail = getJson("$API_BASE/v1/catalog/$storefront/albums/${encodeUriComponent(id)}?extend=editorialVideo") ?: return null
        val video = detail.path("data", 0, "attributes", "editorialVideo") as? JsonObject ?: return null
        val url =
            APPLE_MOTION_KEYS.firstNotNullOfOrNull { key ->
                (video[key] as? JsonObject)?.get("video")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            } ?: return null
        return AnimatedCover(url, "apple")
    }

    private suspend fun getJson(url: String): JsonElement? {
        for (attempt in 0..1) {
            val token = tokens.token(forceRefresh = attempt == 1) ?: return null
            val headers =
                mapOf(
                    "Authorization" to "Bearer $token",
                    "Origin" to WEB_BASE,
                    "Accept" to "application/json",
                )
            when (val r = http.getText(url, TIMEOUT_MS, headers)) {
                is Outcome.Ok -> return runCatching { json.parseToJsonElement(r.value) }.getOrNull()
                is Outcome.Err -> if (httpStatusOf(r.error) !in setOf(401, 403) || attempt == 1) return null
            }
        }
        return null
    }

    private fun JsonElement.path(vararg keys: Any): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) {
            cur =
                when (k) {
                    is String -> (cur as? JsonObject)?.get(k)
                    is Int -> (cur as? JsonArray)?.getOrNull(k)
                    else -> null
                } ?: return null
        }
        return cur
    }
}
