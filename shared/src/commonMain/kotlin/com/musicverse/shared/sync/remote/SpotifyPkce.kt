package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.SpotifyTokenSource
import com.musicverse.shared.sync.SyncProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Login Spotify RESMI: Authorization Code + PKCE dengan **Client ID milik pengguna** (dibuat di Spotify Developer
 * Dashboard; Redirect URI = [SpotifyPkce.REDIRECT_URI]). Tidak ada rahasia klien, tidak ada cookie `sp_dc`.
 *
 * Kriptografi (acak + SHA-256) disuntik per platform lewat [PkceCrypto]; commonMain hanya merangkai teksnya.
 */
interface PkceCrypto {
    /** Verifier acak 43..128 karakter dari `[A-Za-z0-9-._~]`. */
    fun newVerifier(): String

    /** `BASE64URL(SHA256(verifier))` tanpa padding. */
    fun challengeS256(verifier: String): String

    /** Nilai `state` acak (anti-CSRF). */
    fun newState(): String
}

/** Satu percobaan login yang sedang berjalan. Disimpan di memori layar login saja (bukan di disk). */
data class SpotifyAuthRequest(
    val url: String,
    val verifier: String,
    val state: String,
)

sealed interface SpotifyCallback {
    data class Code(
        val code: String,
    ) : SpotifyCallback

    /** Pengguna menolak, atau Spotify menjawab galat. [reason] = kode pendek dari Spotify (mis. `access_denied`). */
    data class Denied(
        val reason: String,
    ) : SpotifyCallback

    /** `state` tidak cocok = jawaban bukan dari percobaan ini; abaikan. */
    data object StateMismatch : SpotifyCallback

    data object NotACallback : SpotifyCallback
}

object SpotifyPkce {
    const val REDIRECT_URI = "musicverse://spotify-callback"
    const val AUTHORIZE = "https://accounts.spotify.com/authorize"
    const val TOKEN = "https://accounts.spotify.com/api/token"

    /** Izin untuk membaca pustaka (playlist, album, artis diikuti, podcast) + menambah lagu ke playlist. Tidak pernah meminta izin mengubah/menghapus ikutan atau akun. */
    const val SCOPES =
        "playlist-read-private playlist-read-collaborative playlist-modify-private playlist-modify-public user-library-read user-follow-read"

    /** Client ID Spotify = 32 heksadesimal huruf kecil. Dicek supaya salah ketik ketahuan sebelum membuka WebView. */
    fun isValidClientId(id: String): Boolean = id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' }

    fun begin(
        clientId: String,
        crypto: PkceCrypto,
    ): SpotifyAuthRequest {
        val verifier = crypto.newVerifier()
        val state = crypto.newState()
        val url =
            "$AUTHORIZE?response_type=code" +
                "&client_id=${encodeUriComponent(clientId)}" +
                "&redirect_uri=${encodeUriComponent(REDIRECT_URI)}" +
                "&scope=${encodeUriComponent(SCOPES)}" +
                "&code_challenge_method=S256" +
                "&code_challenge=${encodeUriComponent(crypto.challengeS256(verifier))}" +
                "&state=${encodeUriComponent(state)}"
        return SpotifyAuthRequest(url, verifier, state)
    }

    /** Baca alamat tujuan pengalihan. Bukan alamat callback = [SpotifyCallback.NotACallback]. */
    fun parseCallback(
        url: String,
        expectedState: String,
    ): SpotifyCallback {
        if (!url.startsWith("$REDIRECT_URI?") && url != REDIRECT_URI) return SpotifyCallback.NotACallback
        val query = url.substringAfter('?', "").substringBefore('#')
        val params =
            query
                .split('&')
                .filter { it.isNotEmpty() }
                .associate { it.substringBefore('=') to decodeComponent(it.substringAfter('=', "")) }
        if (params["state"] != expectedState) return SpotifyCallback.StateMismatch
        params["error"]?.let { return SpotifyCallback.Denied(it.take(40)) }
        val code = params["code"]?.takeIf { it.isNotEmpty() } ?: return SpotifyCallback.Denied("no_code")
        return SpotifyCallback.Code(code)
    }

    private fun decodeComponent(s: String): String {
        val out = StringBuilder()
        val bytes = ArrayList<Byte>()

        fun flush() {
            if (bytes.isNotEmpty()) {
                out.append(bytes.toByteArray().decodeToString())
                bytes.clear()
            }
        }
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val hex = if (ch == '%' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                bytes += hex.toByte()
                i += 3
            } else {
                flush()
                out.append(if (ch == '+') ' ' else ch)
                i++
            }
        }
        flush()
        return out.toString()
    }
}

/** Token tersimpan (satu string JSON di [AccountSessionStore], terenkripsi di Android). */
internal data class SpotifyTokens(
    val access: String,
    val refresh: String,
    val expiresAtMs: Long,
) {
    fun encode(): String =
        buildJsonObject {
            put("a", access)
            put("r", refresh)
            put("e", expiresAtMs)
        }.toString()

    companion object {
        fun decode(text: String): SpotifyTokens? {
            val json = parseJsonOrNull(text) ?: return null
            val a = json.at("a").str() ?: return null
            val r = json.at("r").str() ?: return null
            val e = (json.at("e") as? JsonPrimitive)?.longOrNull ?: return null
            return SpotifyTokens(a, r, e)
        }
    }
}

/** Kunci KV (BUKAN rahasia) untuk Client ID Spotify milik pengguna. */
const val SPOTIFY_CLIENT_ID_KEY = "sync.spotify.client_id"

private const val TIMEOUT_MS = 20_000L

/** Segarkan token sebelum habis dengan selisih ini, supaya tidak habis di tengah sinkron. */
private const val EXPIRY_SKEW_MS = 60_000L

/**
 * [SpotifyTokenSource] PKCE. Tidak pernah membuka UI: bila belum login atau refresh token dicabut mengembalikan
 * [MvError.PermissionDenied] (pemanggil menampilkan "Masuk lagi"). [exchange] dipanggil layar login sekali setelah
 * mendapat kode.
 */
class SpotifyPkceTokenSource(
    private val http: ApiHttp,
    private val sessions: AccountSessionStore,
    private val settings: KeyValueStore,
    private val clock: Clock,
) : SpotifyTokenSource {
    private val lock = Mutex()

    private suspend fun storedClientId(): String? = settings.get(SPOTIFY_CLIENT_ID_KEY)?.takeIf { SpotifyPkce.isValidClientId(it) }

    /** Tukar [code] dengan token lalu simpan. */
    suspend fun exchange(
        code: String,
        verifier: String,
    ): AppResult<Unit> =
        lock.withLock {
            val id = storedClientId() ?: return@withLock Outcome.Err(MvError.PermissionDenied)
            val form =
                mapOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to SpotifyPkce.REDIRECT_URI,
                    "client_id" to id,
                    "code_verifier" to verifier,
                )
            when (val r = tokenCall(form, previousRefresh = null)) {
                is Outcome.Ok -> {
                    sessions.save(SyncProvider.Spotify, r.value.encode())
                    Outcome.Ok(Unit)
                }
                is Outcome.Err -> r
            }
        }

    override suspend fun accessToken(): AppResult<String> =
        lock.withLock {
            val stored =
                sessions.cookie(SyncProvider.Spotify)?.let { SpotifyTokens.decode(it) }
                    ?: return@withLock Outcome.Err(MvError.PermissionDenied)
            if (clock.nowMs() < stored.expiresAtMs - EXPIRY_SKEW_MS) return@withLock Outcome.Ok(stored.access)
            val id = storedClientId() ?: return@withLock Outcome.Err(MvError.PermissionDenied)
            val form = mapOf("grant_type" to "refresh_token", "refresh_token" to stored.refresh, "client_id" to id)
            when (val r = tokenCall(form, previousRefresh = stored.refresh)) {
                is Outcome.Ok -> {
                    sessions.save(SyncProvider.Spotify, r.value.encode())
                    Outcome.Ok(r.value.access)
                }
                is Outcome.Err -> {
                    // 400 invalid_grant = refresh token dicabut/kedaluwarsa: sesi tidak berguna lagi, minta masuk ulang.
                    val revoked = (r.error as? MvError.BadResponse)?.detail == "http_400"
                    if (revoked) {
                        sessions.clear(SyncProvider.Spotify)
                        Outcome.Err(MvError.PermissionDenied)
                    } else {
                        r
                    }
                }
            }
        }

    private suspend fun tokenCall(
        form: Map<String, String>,
        previousRefresh: String?,
    ): AppResult<SpotifyTokens> {
        val text =
            when (val r = http.postForm(SpotifyPkce.TOKEN, form, TIMEOUT_MS)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val json = parseJsonOrNull(text) ?: return Outcome.Err(MvError.BadResponse("token_not_json"))
        val access = json.at("access_token").str() ?: return Outcome.Err(MvError.BadResponse("token_no_access"))
        // Spotify boleh tidak mengirim refresh_token baru saat refresh: pakai yang lama.
        val refresh = json.at("refresh_token").str() ?: previousRefresh ?: return Outcome.Err(MvError.BadResponse("token_no_refresh"))
        val seconds = (json.at("expires_in") as? JsonPrimitive)?.longOrNull ?: 3600L
        return Outcome.Ok(SpotifyTokens(access, refresh, clock.nowMs() + seconds * 1000L))
    }
}
