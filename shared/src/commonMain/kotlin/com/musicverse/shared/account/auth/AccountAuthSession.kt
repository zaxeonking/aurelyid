package com.musicverse.shared.account.auth

/** Tokens are secrets: implementations must encrypt at rest and must never log their values. */
data class AccountAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String?,
    val expiresAtEpochSeconds: Long,
)

interface AccountAuthSessionStore {
    suspend fun read(): AccountAuthSession?
    suspend fun save(session: AccountAuthSession)
    suspend fun clear()
}

sealed interface AccountAuthResult {
    data class SignedIn(val session: AccountAuthSession) : AccountAuthResult
    data object EmailVerificationRequired : AccountAuthResult
    data object SignedOut : AccountAuthResult
}
