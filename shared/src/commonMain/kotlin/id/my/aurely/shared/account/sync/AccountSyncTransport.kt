package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

interface AccountSyncTransport {
    suspend fun fetchPlaylists(): AppResult<JsonElement>

    suspend fun fetchPlaylistTracks(): AppResult<JsonElement>

    suspend fun fetchFollowedArtists(): AppResult<JsonElement>

    suspend fun fetchSettings(): AppResult<JsonElement>

    suspend fun upsertPlaylists(rows: JsonArray): AppResult<String>

    suspend fun upsertPlaylistTracks(rows: JsonArray): AppResult<String>

    suspend fun upsertFollowedArtists(rows: JsonArray): AppResult<String>

    suspend fun upsertSettings(rows: JsonArray): AppResult<String>

    fun setUploadProgress(listener: ((done: Int, total: Int) -> Unit)?) {}
}
