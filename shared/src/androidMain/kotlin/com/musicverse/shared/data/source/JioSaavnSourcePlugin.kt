package com.musicverse.shared.data.source

import android.util.Base64
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.SourcePlugin
import com.musicverse.shared.domain.source.StreamSource
import com.musicverse.shared.domain.source.WantedTrack
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * JioSaavn audio source. The service exposes AAC renditions; it is not a lossless source.
 * Search metadata is held only for the lifetime of this plugin instance because the media URL is derived
 * from the encrypted URL returned by the search endpoint.
 */
class JioSaavnSourcePlugin(
    private val http: ApiHttp,
) : SourcePlugin {
    override val id: String = "jiosaavn"
    override val displayName: String = "JioSaavn"

    override fun supports(wanted: WantedTrack): Boolean = !wanted.podcast

    private val json = Json { ignoreUnknownKeys = true }
    private val songs = ConcurrentHashMap<String, SaavnSong>()

    override suspend fun search(query: String): List<SourceHit> {
        val url = buildString {
            append(API)
            append("?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=10&q=")
            append(encode(query))
        }
        val body = when (val result = http.getText(url, REQUEST_TIMEOUT_MS, HEADERS)) {
            is Outcome.Ok -> result.value
            is Outcome.Err -> throw SourceRequestException("jiosaavn_search_failed")
        }
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw SourceRequestException("jiosaavn_invalid_response")
        val rows = root["results"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val more = item["more_info"] as? JsonObject ?: return@mapNotNull null
            val id = item.string("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val encrypted = more.string("encrypted_media_url")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val artistMap = more["artistMap"] as? JsonObject
            val primaryArtists = (artistMap?.get("primary_artists") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.string("name")?.let(::unescape) }
                .orEmpty()
            val artist = primaryArtists.joinToString(", ").ifBlank {
                item.string("subtitle")?.let(::unescape).orEmpty()
            }
            val title = item.string("title")?.let(::unescape)?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            val album = more.string("album")?.let(::unescape).orEmpty()
            val duration = more.string("duration")?.toDoubleOrNull()
            val cover = item.string("image")?.takeIf(String::isNotBlank).orEmpty()
            val has320 = more.string("320kbps").equals("true", ignoreCase = true)
            songs[id] = SaavnSong(encrypted, has320)
            SourceHit(
                id = id,
                title = title,
                artist = artist,
                album = album,
                durationSeconds = duration,
                coverUrl = cover,
            )
        }
    }

    override suspend fun streams(hitId: String): List<StreamSource> {
        val song = songs[hitId] ?: throw SourceRequestException("jiosaavn_result_expired")
        val base = decrypt(song.encryptedUrl) ?: throw SourceRequestException("jiosaavn_media_url_invalid")
        val offered = renditionPattern.find(base)
        val available = if (song.has320) listOf(320, 160, 96) else listOf(160, 96)
        return available.map { kbps ->
            val url = if (offered == null) base else {
                base.replaceRange(offered.range, "_$kbps.${offered.groupValues[2]}")
            }
            StreamSource(
                url = url,
                bitrate = kbps * 1_000,
                mime = "audio/mp4; codecs=\"mp4a.40.2\"",
                userAgent = USER_AGENT,
                expiresAtMs = null,
                loudnessDb = null,
            )
        }
    }

    private fun decrypt(encrypted: String): String? = runCatching {
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(MEDIA_KEY.toByteArray(Charsets.UTF_8), "DES"))
        val bytes = Base64.decode(encrypted.trim(), Base64.DEFAULT)
        cipher.doFinal(bytes).toString(Charsets.UTF_8).trim()
    }.getOrNull()?.takeIf { it.startsWith("https://") }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun unescape(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .trim()

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private data class SaavnSong(
        val encryptedUrl: String,
        val has320: Boolean,
    )

    private companion object {
        const val API = "https://www.jiosaavn.com/api.php"
        const val MEDIA_KEY = "38346591"
        const val REQUEST_TIMEOUT_MS = 12_000L
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
        val HEADERS = mapOf(
            "Accept" to "application/json",
            "User-Agent" to USER_AGENT,
            "Cookie" to "explicit_content=1",
        )
        val renditionPattern = Regex("_(12|48|96|160|320)\\.(mp4|m4a|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
    }
}
