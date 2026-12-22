package id.my.aurely.shared.library

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.LIKED_PODCASTS_ID
import id.my.aurely.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

const val PODCAST_PLAYLISTS_KEY = "mv:podcastPlaylists:v1"

const val MAX_PODCAST_IDS = 200

fun parsePodcastIds(raw: String?): Set<String> {
    if (raw == null) return emptySet()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptySet()
    val out = LinkedHashSet<String>()
    for (item in array) {
        val id = (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
        if (id.isEmpty() || id == LIKED_ID || id == LIKED_PODCASTS_ID) continue
        out += id
        if (out.size >= MAX_PODCAST_IDS) break
    }
    return out
}

fun encodePodcastIds(ids: Set<String>): String =
    buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }.toString()

fun podcastIdsWith(
    ids: Set<String>,
    id: String,
    podcast: Boolean,
): Set<String> =
    when {
        id == LIKED_ID || id == LIKED_PODCASTS_ID -> ids
        podcast -> if (id in ids) ids else (LinkedHashSet(ids).also { it.add(id) }).toSet()
        else -> ids - id
    }

fun List<UserPlaylist>.withoutPodcasts(ids: Set<String>): List<UserPlaylist> = filter { it.id !in ids && it.id != LIKED_PODCASTS_ID }

fun List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>.withoutPodcastSummaries(ids: Set<String>): List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary> =
    filter { it.id !in ids && it.id != LIKED_PODCASTS_ID }

fun List<UserPlaylist>.podcastsOnly(ids: Set<String>): List<UserPlaylist> {
    val shown = filter { (it.id in ids || it.id == LIKED_PODCASTS_ID) && it.id != LIKED_ID }
    return shown.filter { it.id == LIKED_PODCASTS_ID } + shown.filter { it.id != LIKED_PODCASTS_ID }
}

fun List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>.podcastSummariesOnly(ids: Set<String>): List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary> {
    val shown = filter { (it.id in ids || it.id == LIKED_PODCASTS_ID) && it.id != LIKED_ID }
    return shown.filter { it.id == LIKED_PODCASTS_ID } + shown.filter { it.id != LIKED_PODCASTS_ID }
}

class PodcastPlaylistStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): Set<String> = parsePodcastIds(store.get(PODCAST_PLAYLISTS_KEY)) + LIKED_PODCASTS_ID

    suspend fun write(ids: Set<String>) {
        store.set(PODCAST_PLAYLISTS_KEY, encodePodcastIds(ids - LIKED_PODCASTS_ID))
    }
}
