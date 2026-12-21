package com.musicverse.shared.account.sync

import com.musicverse.shared.core.result.AppResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * Lapisan angkut sync akun yang dipakai [AccountCloudSyncEngine]. Bentuk baris sengaja sama dengan tabel Supabase
 * (`mv_playlists`, `mv_playlist_tracks`, `mv_followed_artists`, `mv_user_settings`) supaya logika merge tidak berubah.
 * Implementasi: [SupabaseAccountSyncApi] (lama) dan [FirestoreAccountSyncApi] (6.1.1, mengikuti login Firebase).
 */
interface AccountSyncTransport {
    suspend fun fetchPlaylists(): AppResult<JsonElement>

    suspend fun fetchPlaylistTracks(): AppResult<JsonElement>

    suspend fun fetchFollowedArtists(): AppResult<JsonElement>

    suspend fun fetchSettings(): AppResult<JsonElement>

    suspend fun upsertPlaylists(rows: JsonArray): AppResult<String>

    suspend fun upsertPlaylistTracks(rows: JsonArray): AppResult<String>

    suspend fun upsertFollowedArtists(rows: JsonArray): AppResult<String>

    suspend fun upsertSettings(rows: JsonArray): AppResult<String>

    /** Pendengar kemajuan unggah daftar lagu (selesai, total playlist). Bawaan: tidak dipakai (Supabase lama). */
    fun setUploadProgress(listener: ((done: Int, total: Int) -> Unit)?) {}
}
