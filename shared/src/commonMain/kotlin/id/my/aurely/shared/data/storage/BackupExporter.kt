package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.formatDuration
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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

class BackupExporter(
    private val library: LibraryRepository,
    private val userPlaylists: UserPlaylistRepository,
    private val playLog: PlayLogRepository,
    private val store: KeyValueStore,
    private val clock: Clock,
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
