package id.my.aurely.shared.sync

interface AccountSessionStore {
    suspend fun cookie(provider: SyncProvider): String?

    suspend fun save(
        provider: SyncProvider,
        cookie: String,
    )

    suspend fun clear(provider: SyncProvider)
}

interface SpotifyTokenSource {
    suspend fun accessToken(): id.my.aurely.shared.core.result.AppResult<String>

    suspend fun clientId(): String? = null

    suspend fun rejected(accessToken: String) {}
}

fun interface Sha1Hex {
    fun hex(input: String): String
}
