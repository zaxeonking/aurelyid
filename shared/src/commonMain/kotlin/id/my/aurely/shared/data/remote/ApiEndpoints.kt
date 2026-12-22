package id.my.aurely.shared.data.remote

data class ApiEndpoints(
    val nexaBaseUrl: String? = null,
    val spotifyFetchPlaylistHash: String? = null,
    val spotifyQueryPlaylistHash: String? = null,
    val youtubeMusicApiKey: String? = null,
    val youtubeMusicSuggestApiKey: String? = null,
    val kyzzBaseUrl: String? = null,
) {
    fun nexaBase(): String? = nexaBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun kyzzBase(): String? = kyzzBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun fetchPlaylistHash(): String? = spotifyFetchPlaylistHash?.trim()?.takeIf { it.isNotEmpty() }

    fun queryPlaylistHash(): String? = spotifyQueryPlaylistHash?.trim()?.takeIf { it.isNotEmpty() }

    fun youtubeMusicKey(): String? = youtubeMusicApiKey?.trim()?.takeIf { it.isNotEmpty() }

    fun youtubeSuggestKey(): String? = youtubeMusicSuggestApiKey?.trim()?.takeIf { it.isNotEmpty() }
}
