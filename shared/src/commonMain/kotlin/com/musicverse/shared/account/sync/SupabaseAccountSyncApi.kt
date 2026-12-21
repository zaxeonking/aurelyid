package com.musicverse.shared.account.sync

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.data.remote.ApiHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Low-level Account Cloud Sync transport. This class never handles passwords or stores tokens.
 * The caller must provide the current Supabase access token from the secure Auth session store.
 * RLS remains the authority: user_id in the payload is checked against auth.uid() by Postgres.
 *
 * V2 uses stable track IDs for playlist-track upserts and exposes an atomic reorder RPC. It still
 * does not issue DELETE requests, so a partial/old device snapshot cannot erase cloud data.
 * Local SQLDelight mapping and merge policy live above this transport.
 */
class SupabaseAccountSyncApi(
    private val http: ApiHttp,
    private val projectUrl: String,
    private val publishableKey: String,
    private val accessToken: suspend () -> String?,
) : AccountSyncTransport {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun fetchPlaylists(): AppResult<JsonElement> = fetch("mv_playlists", "playlist_id.asc")
    override suspend fun fetchPlaylistTracks(): AppResult<JsonElement> = fetch("mv_playlist_tracks", "playlist_id.asc,position.asc")
    suspend fun fetchLikedTracks(): AppResult<JsonElement> = fetch("mv_liked_tracks", "track_id.asc")
    override suspend fun fetchFollowedArtists(): AppResult<JsonElement> = fetch("mv_followed_artists", "artist_id.asc")
    override suspend fun fetchSettings(): AppResult<JsonElement> = fetch("mv_user_settings", "setting_key.asc")

    override suspend fun upsertPlaylists(rows: JsonArray): AppResult<String> = upsert("mv_playlists", "user_id,playlist_id", rows)
    override suspend fun upsertPlaylistTracks(rows: JsonArray): AppResult<String> = upsert("mv_playlist_tracks", "user_id,playlist_id,track_id", rows)
    suspend fun upsertLikedTracks(rows: JsonArray): AppResult<String> = upsert("mv_liked_tracks", "user_id,track_id", rows)
    override suspend fun upsertFollowedArtists(rows: JsonArray): AppResult<String> = upsert("mv_followed_artists", "user_id,artist_id", rows)
    override suspend fun upsertSettings(rows: JsonArray): AppResult<String> = upsert("mv_user_settings", "user_id,setting_key", rows)

    /** Atomically reorders existing cloud tracks; it never adds or removes playlist entries. */
    suspend fun reorderPlaylistTracks(playlistId: String, positions: JsonArray): AppResult<String> {
        val token = accessToken() ?: return com.musicverse.shared.core.result.Outcome.Err(
            com.musicverse.shared.core.error.MvError.BadResponse("account_session_missing"),
        )
        if (playlistId.isBlank()) return com.musicverse.shared.core.result.Outcome.Err(
            com.musicverse.shared.core.error.MvError.BadResponse("playlist_id_required"),
        )
        val body = buildJsonObject {
            put("p_playlist_id", JsonPrimitive(playlistId))
            put("p_positions", positions)
        }
        return http.postJson(
            url = "$projectUrl/rest/v1/rpc/mv_reorder_playlist_tracks",
            jsonBody = body.toString(),
            timeoutMs = REQUEST_TIMEOUT_MS,
            extraHeaders = headers(token),
        )
    }

    private suspend fun fetch(table: String, orderBy: String): AppResult<JsonElement> {
        val token = accessToken() ?: return com.musicverse.shared.core.result.Outcome.Err(
            com.musicverse.shared.core.error.MvError.BadResponse("account_session_missing"),
        )
        val all = mutableListOf<JsonElement>()
        var offset = 0
        while (true) {
            val result = http.getText(
                url = "$projectUrl/rest/v1/$table?select=*&order=$orderBy",
                timeoutMs = REQUEST_TIMEOUT_MS,
                extraHeaders = headers(token) + ("Range" to "$offset-${offset + PAGE_SIZE - 1}"),
            )
            when (result) {
                is com.musicverse.shared.core.result.Outcome.Err -> return result
                is com.musicverse.shared.core.result.Outcome.Ok -> try {
                    val page = json.parseToJsonElement(result.value) as? JsonArray
                        ?: return com.musicverse.shared.core.result.Outcome.Err(
                            com.musicverse.shared.core.error.MvError.BadResponse("account_sync_invalid_json"),
                        )
                    all.addAll(page)
                    if (page.size < PAGE_SIZE) break
                    offset += PAGE_SIZE
                    if (offset > MAX_FETCH_ROWS) return com.musicverse.shared.core.result.Outcome.Err(
                        com.musicverse.shared.core.error.MvError.BadResponse("account_sync_limit_exceeded"),
                    )
                } catch (_: Exception) {
                    return com.musicverse.shared.core.result.Outcome.Err(
                        com.musicverse.shared.core.error.MvError.BadResponse("account_sync_invalid_json"),
                    )
                }
            }
        }
        return com.musicverse.shared.core.result.Outcome.Ok(JsonArray(all))
    }

    private suspend fun upsert(table: String, conflict: String, rows: JsonArray): AppResult<String> {
        val token = accessToken() ?: return com.musicverse.shared.core.result.Outcome.Err(
            com.musicverse.shared.core.error.MvError.BadResponse("account_session_missing"),
        )
        if (rows.isEmpty()) return com.musicverse.shared.core.result.Outcome.Ok("")
        for (start in rows.indices step UPSERT_BATCH_SIZE) {
            val batch = JsonArray(rows.drop(start).take(UPSERT_BATCH_SIZE))
            when (val result = http.postJson(
                url = "$projectUrl/rest/v1/$table?on_conflict=$conflict",
                jsonBody = batch.toString(),
                timeoutMs = REQUEST_TIMEOUT_MS,
                extraHeaders = headers(token) + ("Prefer" to "resolution=merge-duplicates,return=minimal"),
            )) {
                is com.musicverse.shared.core.result.Outcome.Err -> return result
                is com.musicverse.shared.core.result.Outcome.Ok -> Unit
            }
        }
        return com.musicverse.shared.core.result.Outcome.Ok("")
    }

    private fun headers(token: String) = mapOf(
        "apikey" to publishableKey,
        "Authorization" to "Bearer $token",
        "Accept" to "application/json",
    )

    private companion object {
        const val REQUEST_TIMEOUT_MS = 20_000L
        const val PAGE_SIZE = 1000
        const val MAX_FETCH_ROWS = 250_000
        const val UPSERT_BATCH_SIZE = 500
    }
}
