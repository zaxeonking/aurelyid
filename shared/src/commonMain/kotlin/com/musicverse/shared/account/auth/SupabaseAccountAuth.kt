package com.musicverse.shared.account.auth

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import kotlinx.serialization.json.*

/** Supabase Auth REST client. Passwords are sent only over HTTPS to Supabase Auth; clients never hash/store them. */
class SupabaseAccountAuth(
    private val http: ApiHttp,
    private val projectUrl: String,
    private val publishableKey: String,
    private val sessions: AccountAuthSessionStore,
    private val nowEpochSeconds: () -> Long,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun register(email: String, password: String, username: String): AppResult<AccountAuthResult> =
        requestAuth("signup", buildJsonObject {
            put("email", email.trim()); put("password", password)
            put("data", buildJsonObject { put("username", username.trim().lowercase()) })
        })

    suspend fun login(email: String, password: String): AppResult<AccountAuthResult> =
        requestAuth("token?grant_type=password", buildJsonObject { put("email", email.trim()); put("password", password) })

    suspend fun resetPassword(email: String, redirectTo: String? = null): AppResult<Unit> {
        val body = buildJsonObject {
            put("email", email.trim())
            if (!redirectTo.isNullOrBlank()) put("redirect_to", redirectTo)
        }
        return mapUnit(http.postJson("$projectUrl/auth/v1/recover", body.toString(), TIMEOUT, publicHeaders()))
    }

    suspend fun updatePassword(newPassword: String): AppResult<Unit> {
        val token = validAccessToken() ?: return Outcome.Err(MvError.BadResponse("account_session_missing"))
        val result = http.putJson("$projectUrl/auth/v1/user", buildJsonObject { put("password", newPassword) }.toString(), TIMEOUT, authHeaders(token))
        return mapUnit(result)
    }

    suspend fun logout(): AppResult<Unit> {
        val current = sessions.read()
        if (current == null) { sessions.clear(); return Outcome.Ok(Unit) }
        // Local logout must work even when the device is offline; server revocation is best-effort.
        http.postJson("$projectUrl/auth/v1/logout", "{}", TIMEOUT, authHeaders(current.accessToken))
        sessions.clear()
        return Outcome.Ok(Unit)
    }

    /** Returns a non-expired access token, refreshing before expiry. */
    suspend fun validAccessToken(): String? {
        val current = sessions.read() ?: return null
        if (current.expiresAtEpochSeconds > nowEpochSeconds() + 60) return current.accessToken
        val result = http.postJson(
            "$projectUrl/auth/v1/token?grant_type=refresh_token",
            buildJsonObject { put("refresh_token", current.refreshToken) }.toString(), TIMEOUT, publicHeaders(),
        )
        return when (result) {
            is Outcome.Err -> { sessions.clear(); null }
            is Outcome.Ok -> {
                val refreshed = parseSession(result.value)
                if (refreshed == null) sessions.clear() else sessions.save(refreshed)
                refreshed?.accessToken
            }
        }
    }

    suspend fun restoreSession(): AccountAuthSession? {
        val token = validAccessToken() ?: return null
        return sessions.read()?.takeIf { it.accessToken == token }
    }

    private suspend fun requestAuth(path: String, body: JsonObject): AppResult<AccountAuthResult> {
        val result = http.postJson("$projectUrl/auth/v1/$path", body.toString(), TIMEOUT, publicHeaders())
        return when (result) {
            is Outcome.Err -> result
            is Outcome.Ok -> {
                val session = parseSession(result.value)
                if (session != null) {
                    sessions.save(session)
                    Outcome.Ok(AccountAuthResult.SignedIn(session))
                } else {
                    val user = runCatching { json.parseToJsonElement(result.value).jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
                    if (user != null) Outcome.Ok(AccountAuthResult.EmailVerificationRequired)
                    else Outcome.Err(MvError.BadResponse("account_auth_invalid_response"))
                }
            }
        }
    }

    private fun parseSession(raw: String): AccountAuthSession? = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        val user = root["user"]?.jsonObject ?: root
        val access = root["access_token"]?.jsonPrimitive?.content ?: return null
        val refresh = root["refresh_token"]?.jsonPrimitive?.content ?: return null
        val uid = user["id"]?.jsonPrimitive?.content ?: return null
        val expiresAt = root["expires_at"]?.jsonPrimitive?.longOrNull
            ?: (nowEpochSeconds() + (root["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L))
        AccountAuthSession(access, refresh, uid, user["email"]?.jsonPrimitive?.contentOrNull, expiresAt)
    }.getOrNull()

    private fun publicHeaders() = mapOf("apikey" to publishableKey, "Accept" to "application/json")
    private fun authHeaders(token: String) = publicHeaders() + ("Authorization" to "Bearer $token")
    private fun mapUnit(result: AppResult<String>): AppResult<Unit> = when (result) {
        is Outcome.Err -> result
        is Outcome.Ok -> Outcome.Ok(Unit)
    }

    private companion object { const val TIMEOUT = 20_000L }
}
