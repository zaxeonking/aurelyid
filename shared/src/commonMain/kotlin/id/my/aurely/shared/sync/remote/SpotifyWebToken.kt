package id.my.aurely.shared.sync.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.sync.AccountSessionStore
import id.my.aurely.shared.sync.SpotifyTokenSource
import id.my.aurely.shared.sync.SyncProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class SpotifyWebToken(
    val access: String,
    val expiresAtMs: Long,
    val clientId: String? = null,
) {
    fun encode(): String =
        buildJsonObject {
            put("m", WEB_MARKER)
            put("a", access)
            put("e", expiresAtMs)
            if (clientId != null) put("c", clientId)
        }.toString()

    companion object {
        const val WEB_MARKER = "web"

        fun decode(text: String): SpotifyWebToken? {
            val json = parseJsonOrNull(text) ?: return null
            if (json.at("m").str() != WEB_MARKER) return null
            val a = json.at("a").str() ?: return null
            val e = (json.at("e") as? JsonPrimitive)?.longOrNull ?: return null
            return SpotifyWebToken(a, e, json.at("c").str())
        }
    }
}

object SpotifyWebSession {
    private const val FALLBACK_LIFETIME_MS = 50 * 60_000L
    private const val MIN_TOKEN_LEN = 20
    private const val MAX_TOKEN_LEN = 4096

    internal const val EXPIRY_SKEW_MS = 60_000L

    fun parseTokenPayload(
        body: String,
        nowMs: Long,
    ): SpotifyWebToken? {
        if (body.length > 16_384) return null
        val json = parseJsonOrNull(body) ?: return null
        if ((json.at("isAnonymous") as? JsonPrimitive)?.booleanOrNull == true) return null
        val access = json.at("accessToken").str() ?: return null
        if (access.length !in MIN_TOKEN_LEN..MAX_TOKEN_LEN || access.any { it.isWhitespace() }) return null
        val expires = (json.at("accessTokenExpirationTimestampMs") as? JsonPrimitive)?.longOrNull ?: (nowMs + FALLBACK_LIFETIME_MS)
        if (expires <= nowMs + EXPIRY_SKEW_MS) return null
        val clientId = json.at("clientId").str()?.takeIf { it.length in 8..64 && it.all { c -> c.isLetterOrDigit() } }
        return SpotifyWebToken(access, expires, clientId)
    }

    fun isAnonymousPayload(body: String): Boolean {
        if (body.length > 16_384) return false
        val json = parseJsonOrNull(body) ?: return false
        return (json.at("isAnonymous") as? JsonPrimitive)?.booleanOrNull == true
    }

    suspend fun save(
        sessions: AccountSessionStore,
        token: SpotifyWebToken,
    ) = sessions.save(SyncProvider.Spotify, token.encode())

    fun isWebSession(stored: String): Boolean = SpotifyWebToken.decode(stored) != null

    fun isExpiredWeb(
        stored: String,
        nowMs: Long,
    ): Boolean {
        val web = SpotifyWebToken.decode(stored) ?: return false
        return nowMs >= web.expiresAtMs - EXPIRY_SKEW_MS
    }
}

sealed interface WebRefreshOutcome {
    data class Token(
        val payload: String,
    ) : WebRefreshOutcome

    data object SessionGone : WebRefreshOutcome

    data object Unavailable : WebRefreshOutcome
}

fun interface SpotifyWebRefresher {
    suspend fun refresh(): WebRefreshOutcome
}

class SpotifyAutoTokenSource(
    private val official: SpotifyTokenSource,
    private val sessions: AccountSessionStore,
    private val clock: Clock,
    private val refresher: SpotifyWebRefresher? = null,
) : SpotifyTokenSource {
    private val refreshLock = Mutex()

    private fun alive(token: SpotifyWebToken): Boolean = clock.nowMs() < token.expiresAtMs - SpotifyWebSession.EXPIRY_SKEW_MS

    override suspend fun clientId(): String? =
        sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) }?.clientId

    override suspend fun rejected(accessToken: String) {
        refreshLock.withLock {
            val web = sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) } ?: return
            if (web.access == accessToken && web.expiresAtMs > 0L) SpotifyWebSession.save(sessions, web.copy(expiresAtMs = 0L))
        }
    }

    override suspend fun accessToken(): AppResult<String> {
        val stored = sessions.cookie(SyncProvider.Spotify) ?: return Outcome.Err(MvError.PermissionDenied)
        val web = SpotifyWebToken.decode(stored) ?: return official.accessToken()
        if (alive(web)) return Outcome.Ok(web.access)
        val silent = refresher ?: return Outcome.Err(MvError.PermissionDenied)
        return refreshLock.withLock { refreshLocked(silent) }
    }

    private suspend fun refreshLocked(silent: SpotifyWebRefresher): AppResult<String> {
        val current = sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) }
        if (current == null) return Outcome.Err(MvError.PermissionDenied)
        if (alive(current)) return Outcome.Ok(current.access)
        return when (val out = silent.refresh()) {
            is WebRefreshOutcome.Token -> {
                val fresh = SpotifyWebSession.parseTokenPayload(out.payload, clock.nowMs())
                if (fresh == null) {
                    Outcome.Err(MvError.Network(timedOut = false))
                } else {
                    SpotifyWebSession.save(sessions, fresh)
                    Outcome.Ok(fresh.access)
                }
            }
            WebRefreshOutcome.SessionGone -> Outcome.Err(MvError.PermissionDenied)
            WebRefreshOutcome.Unavailable -> Outcome.Err(MvError.Network(timedOut = true))
        }
    }
}
