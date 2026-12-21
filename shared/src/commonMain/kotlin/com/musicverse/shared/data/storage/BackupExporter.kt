package com.musicverse.shared.data.storage

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.formatDuration
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Lagu dalam bentuk `PlaylistTrack` legacy (whitelist `toStoredTrack`): durasi "m:ss", url = tautan lagu. */
private fun Track.toLegacyJson(): JsonObject =
    buildJsonObject {
        put("id", id.value)
        put("title", title)
        put("artists", artistText)
        put("album", album)
        put("duration", durationSeconds?.let { formatDuration(it.toDouble()) } ?: "")
        put("cover", coverUrl ?: "")
        put("url", externalUrl ?: "")
    }

private fun SavedPlaylist.toLegacyJson(): JsonObject =
    buildJsonObject {
        put("id", playlist.id)
        put("url", playlist.url)
        put("title", playlist.title)
        put("cover", playlist.coverUrl ?: "")
        playlist.author?.let { put("author", it) }
        put("tracks", JsonArray(playlist.tracks.map { it.toLegacyJson() }))
        put("savedAt", savedAt)
    }

private fun UserPlaylist.toLegacyJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("tracks", JsonArray(tracks.map { it.toLegacyJson() }))
        sourceId?.let { put("sourceId", it) }
        if (pinned) put("pinned", true)
    }

private fun RecentPlay.toLegacyJson(): JsonObject =
    buildJsonObject {
        put("track", track.toLegacyJson())
        put("playedAt", playedAt)
        playlistId?.let {
            put("playlistId", it)
            playlistTitle?.let { title -> put("playlistTitle", title) }
        }
    }

private fun PlayLogEntry.toLegacyJson(): JsonObject =
    buildJsonObject {
        put("track", track.toLegacyJson())
        put("at", at)
        if (fromNativeJournal) put("native", true)
    }

private fun versioned(
    field: String,
    items: List<JsonElement>,
): String =
    buildJsonObject {
        put("version", 1)
        put(field, JsonArray(items))
    }.toString()

/**
 * Membuat teks berkas cadangan dari data aplikasi (D10-4, D10-6): wadah `backup.ts` legacy dengan nilai berformat
 * legacy, ditambah `schema: 2`. Isi: Koleksi, Baru diputar, Playlist saya, log putar (selama kosong tidak ditulis),
 * dan semua kunci `kv` yang lolos [isBackupKey] (pengaturan, penanda, preferensi Koleksi). Sesi/prefs pemutar dan
 * unduhan tidak ikut (sama seperti legacy). "Lagu Disukai" yang masih kosong tidak ditulis.
 *
 * Hanya membuat TEKS; menulisnya ke `files/backup/` dan membuka lembar bagikan = urusan platform/UI.
 */
class BackupExporter(
    private val library: LibraryRepository,
    private val userPlaylists: UserPlaylistRepository,
    private val playLog: PlayLogRepository,
    private val store: KeyValueStore,
    private val clock: Clock,
    /** Pengaturan yang disimpan di luar `kv` (mis. tema di SharedPreferences). Hanya kunci yang lolos [isBackupKey] ikut. */
    private val extraItems: suspend () -> Map<String, String> = { emptyMap() },
) {
    suspend fun build(): AppResult<String> =
        guarded {
            val items = LinkedHashMap<String, String>()

            val saved = library.savedPlaylists().first()
            if (saved.isNotEmpty()) items[LegacyKeys.LIBRARY] = versioned("playlists", saved.map { it.toLegacyJson() })

            val recent = library.recent().first()
            if (recent.isNotEmpty()) items[LegacyKeys.RECENT] = versioned("items", recent.map { it.toLegacyJson() })

            val mine = userPlaylists.playlists().first().filterNot { isBuiltInPlaylistId(it.id) && it.tracks.isEmpty() }
            if (mine.isNotEmpty()) {
                items[LegacyKeys.MY_PLAYLISTS] = versioned("playlists", mine.map { it.toLegacyJson() })
            }

            val log = playLog.entries().first()
            if (log.isNotEmpty()) items[LegacyKeys.PLAY_LOG] = versioned("items", log.map { it.toLegacyJson() })

            for (key in store.keys()) {
                if (!isBackupKey(key) || key in items) continue
                val value = store.get(key) ?: continue
                items[key] = value
            }

            for ((key, value) in extraItems()) {
                if (isBackupKey(key) && key !in items) items[key] = value
            }

            Outcome.Ok(
                buildJsonObject {
                    put("app", BACKUP_APP)
                    put("version", BACKUP_VERSION)
                    put("schema", BACKUP_SCHEMA)
                    put("exportedAt", clock.nowMs())
                    put("items", buildJsonObject { for ((k, v) in items) put(k, JsonPrimitive(v)) })
                }.toString(),
            )
        }
}
