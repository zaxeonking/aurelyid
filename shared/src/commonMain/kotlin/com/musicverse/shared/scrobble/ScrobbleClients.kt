package com.musicverse.shared.scrobble

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Apa yang dilakukan pemanggil setelah satu pengiriman gagal. */
enum class FailureKind {
    /** Jaringan/server sementara: coba lagi dengan jeda. */
    Retry,

    /** Kredensial ditolak: berhenti, minta pengguna masuk ulang; entri dibuang. */
    Auth,

    /** Data ditolak server: percuma dicoba ulang; entri dibuang. */
    Permanent,
}

/** Satu pengiriman. [error] null = sukses. */
data class SubmitResult(
    val failure: FailureKind? = null,
) {
    val ok: Boolean get() = failure == null
}

/** Port klien per layanan; tes memakai pemalsu. */
interface ScrobbleClient {
    val provider: ScrobbleProvider

    suspend fun nowPlaying(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
    ): SubmitResult

    suspend fun scrobble(entry: PendingScrobble): SubmitResult
}

internal fun classifyHttpDetail(detail: String): FailureKind =
    when (detail) {
        "http_401", "http_403" -> FailureKind.Auth
        "http_400", "http_404", "http_422" -> FailureKind.Permanent
        else -> FailureKind.Retry // 429, 5xx, tak dikenal
    }

internal fun classifyError(error: MvError): FailureKind =
    if (error is MvError.BadResponse) classifyHttpDetail(error.detail) else FailureKind.Retry

private const val TIMEOUT_MS = 15_000L

/**
 * Last.fm (`ws.audioscrobbler.com/2.0`). Kunci API + rahasia milik pengguna (daftar gratis di last.fm/api), jadi
 * tidak ada rahasia yang tertanam di aplikasi. Tanda tangan: MD5(urut-abjad(nama+nilai) + rahasia), tanpa `format`.
 */
class LastFmClient(
    private val http: ApiHttp,
    private val apiKey: String,
    private val apiSecret: String,
    private val sessionKey: String?,
    private val endpoint: String = LAST_FM_ENDPOINT,
) : ScrobbleClient {
    override val provider: ScrobbleProvider get() = ScrobbleProvider.LastFm

    private val json = Json { ignoreUnknownKeys = true }

    /** Tukar nama pengguna + kata sandi dengan sesi (`auth.getMobileSession`). Kata sandi tidak disimpan. */
    suspend fun login(
        username: String,
        password: String,
    ): AppResult<LastFmSession> {
        val body =
            when (val r = call("auth.getMobileSession", mapOf("username" to username, "password" to password), signed = true)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val session = (body["session"] as? JsonObject) ?: return Outcome.Err(MvError.BadResponse("lastfm_no_session"))
        val key = (session["key"] as? JsonPrimitive)?.contentOrNull ?: return Outcome.Err(MvError.BadResponse("lastfm_no_key"))
        val name = (session["name"] as? JsonPrimitive)?.contentOrNull ?: username
        return Outcome.Ok(LastFmSession(name, key))
    }

    override suspend fun nowPlaying(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
    ): SubmitResult {
        val params = trackParams(artist, title, album, durationSeconds) + ("sk" to (sessionKey ?: return SubmitResult(FailureKind.Auth)))
        return result(call("track.updateNowPlaying", params, signed = true))
    }

    override suspend fun scrobble(entry: PendingScrobble): SubmitResult {
        val params =
            trackParams(entry.artist, entry.title, entry.album, entry.durationSeconds) +
                mapOf("timestamp" to entry.timestampSeconds.toString(), "sk" to (sessionKey ?: return SubmitResult(FailureKind.Auth)))
        return result(call("track.scrobble", params, signed = true))
    }

    private fun trackParams(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
    ): Map<String, String> =
        buildMap {
            put("artist", artist)
            put("track", title)
            if (!album.isNullOrBlank()) put("album", album)
            if (durationSeconds != null && durationSeconds > 0) put("duration", durationSeconds.toString())
        }

    private fun result(r: AppResult<JsonObject>): SubmitResult =
        when (r) {
            is Outcome.Ok -> SubmitResult()
            is Outcome.Err -> SubmitResult(classifyError(r.error))
        }

    private suspend fun call(
        method: String,
        extra: Map<String, String>,
        signed: Boolean,
    ): AppResult<JsonObject> {
        val params = LinkedHashMap<String, String>()
        params["method"] = method
        params["api_key"] = apiKey
        params.putAll(extra)
        if (signed) params["api_sig"] = lastFmSignature(params, apiSecret)
        params["format"] = "json"
        val text =
            when (val r = http.postForm(endpoint, params, TIMEOUT_MS)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val parsed =
            try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return Outcome.Err(MvError.BadResponse("lastfm_bad_json"))
        val code = (parsed["error"] as? JsonPrimitive)?.intOrNull
        if (code != null) return Outcome.Err(MvError.BadResponse(lastFmErrorDetail(code)))
        return Outcome.Ok(parsed)
    }

    companion object {
        const val LAST_FM_ENDPOINT = "https://ws.audioscrobbler.com/2.0/"
    }
}

data class LastFmSession(
    val username: String,
    val sessionKey: String,
)

/** `api_sig`: parameter diurut abjad, `format` dan `callback` tidak ikut, rahasia ditempel di akhir. */
fun lastFmSignature(
    params: Map<String, String>,
    secret: String,
): String {
    val joined =
        params.entries
            .filter { it.key != "format" && it.key != "callback" }
            .sortedBy { it.key }
            .joinToString("") { it.key + it.value }
    return md5Hex(joined + secret)
}

/**
 * Kode galat Last.fm -> detail yang dikenali [classifyHttpDetail]: 4/9/10/14/15/26 = kredensial/sesi (Auth),
 * 6/7/13 = data/tanda tangan salah (Permanent), sisanya (11 offline, 16 sementara, 29 batas laju) = coba lagi.
 * Kode 9 = sesi kedaluwarsa, ditandai tersendiri.
 */
internal fun lastFmErrorDetail(code: Int): String =
    when (code) {
        4, 9, 10, 14, 15, 26 -> "http_401"
        6, 7, 13 -> "http_400"
        else -> "lastfm_$code"
    }

/** ListenBrainz (`api.listenbrainz.org`, atau server sendiri lewat [baseUrl]). Autentikasi `Authorization: Token`. */
class ListenBrainzClient(
    private val http: ApiHttp,
    private val token: String,
    private val baseUrl: String = LISTENBRAINZ_BASE,
) : ScrobbleClient {
    override val provider: ScrobbleProvider get() = ScrobbleProvider.ListenBrainz

    private val headers get() = mapOf("Authorization" to "Token $token")

    /** Nama pengguna dari token, atau galat bila token ditolak. */
    suspend fun validateToken(): AppResult<String> {
        val text =
            when (val r = http.getText("${baseUrl.trimEnd('/')}/1/validate-token", TIMEOUT_MS, headers)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val obj =
            try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return Outcome.Err(MvError.BadResponse("lb_bad_json"))
        val valid = (obj["valid"] as? JsonPrimitive)?.contentOrNull == "true"
        val name = (obj["user_name"] as? JsonPrimitive)?.contentOrNull
        return if (valid && name != null) Outcome.Ok(name) else Outcome.Err(MvError.BadResponse("http_401"))
    }

    override suspend fun nowPlaying(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
    ): SubmitResult = post("playing_now", artist, title, album, durationSeconds, listenedAt = null)

    override suspend fun scrobble(entry: PendingScrobble): SubmitResult =
        post("single", entry.artist, entry.title, entry.album, entry.durationSeconds, entry.timestampSeconds)

    private suspend fun post(
        type: String,
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
        listenedAt: Long?,
    ): SubmitResult {
        val body = listenBody(type, artist, title, album, durationSeconds, listenedAt)
        return when (val r = http.postJson("${baseUrl.trimEnd('/')}/1/submit-listens", body, TIMEOUT_MS, headers)) {
            is Outcome.Ok -> SubmitResult()
            is Outcome.Err -> SubmitResult(classifyError(r.error))
        }
    }

    companion object {
        const val LISTENBRAINZ_BASE = "https://api.listenbrainz.org"
    }
}

/** Badan `submit-listens`. `playing_now` tidak boleh membawa `listened_at`. */
fun listenBody(
    type: String,
    artist: String,
    title: String,
    album: String?,
    durationSeconds: Int?,
    listenedAt: Long?,
): String =
    buildJsonObject {
        put("listen_type", type)
        put(
            "payload",
            buildJsonArray {
                add(
                    buildJsonObject {
                        if (listenedAt != null && type != "playing_now") put("listened_at", listenedAt)
                        put(
                            "track_metadata",
                            buildJsonObject {
                                put("artist_name", artist)
                                put("track_name", title)
                                if (!album.isNullOrBlank()) put("release_name", album)
                                put(
                                    "additional_info",
                                    buildJsonObject {
                                        put("media_player", "MusicVerse")
                                        put("submission_client", "MusicVerse")
                                        if (durationSeconds != null && durationSeconds > 0) put("duration_ms", durationSeconds * 1000L)
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }.toString()
