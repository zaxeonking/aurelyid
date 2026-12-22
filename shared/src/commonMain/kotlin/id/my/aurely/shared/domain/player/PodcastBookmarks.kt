package id.my.aurely.shared.domain.player

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.track.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

const val POD_BOOKMARKS_PREFIX: String = "mv2:pod-bookmarks:v1:"

const val MAX_BOOKMARKS_PER_EPISODE: Int = 50

const val BOOKMARK_MERGE_SECONDS: Int = 3

data class PodcastBookmark(
    val seconds: Int,
    val label: String,
    val createdAtMs: Long,
)

fun addBookmark(
    list: List<PodcastBookmark>,
    seconds: Int,
    label: String,
    nowMs: Long,
): List<PodcastBookmark> {
    val at = seconds.coerceAtLeast(0)
    val near = list.firstOrNull { kotlin.math.abs(it.seconds - at) < BOOKMARK_MERGE_SECONDS }
    val kept = list.filter { it !== near }
    val merged = PodcastBookmark(at, label.trim().ifEmpty { near?.label.orEmpty() }, near?.createdAtMs ?: nowMs)
    val all = (kept + merged).sortedBy { it.seconds }
    return if (all.size <= MAX_BOOKMARKS_PER_EPISODE) all else all.sortedByDescending { it.createdAtMs }.take(MAX_BOOKMARKS_PER_EPISODE).sortedBy { it.seconds }
}

fun removeBookmark(
    list: List<PodcastBookmark>,
    seconds: Int,
): List<PodcastBookmark> = list.filter { it.seconds != seconds }

fun nextBookmark(
    list: List<PodcastBookmark>,
    positionSeconds: Double,
): PodcastBookmark? = list.sortedBy { it.seconds }.firstOrNull { it.seconds > positionSeconds + 1.0 }

fun previousBookmark(
    list: List<PodcastBookmark>,
    positionSeconds: Double,
): PodcastBookmark? = list.sortedBy { it.seconds }.lastOrNull { it.seconds < positionSeconds - 3.0 }

fun bookmarkKey(track: Track): String = POD_BOOKMARKS_PREFIX + radioTrackKey(track)

fun parseBookmarks(raw: String?): List<PodcastBookmark> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    return array
        .mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val s = (o["s"] as? JsonPrimitive)?.doubleOrNull?.toInt()?.takeIf { it >= 0 } ?: return@mapNotNull null
            PodcastBookmark(
                seconds = s,
                label = (o["l"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty(),
                createdAtMs = (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L,
            )
        }.distinctBy { it.seconds }
        .sortedBy { it.seconds }
        .take(MAX_BOOKMARKS_PER_EPISODE)
}

fun bookmarksText(list: List<PodcastBookmark>): String =
    JsonArray(
        list.map {
            JsonObject(mapOf("s" to JsonPrimitive(it.seconds), "l" to JsonPrimitive(it.label), "at" to JsonPrimitive(it.createdAtMs)))
        },
    ).toString()

class PodcastBookmarks(
    private val store: KeyValueStore,
) {
    suspend fun list(track: Track): List<PodcastBookmark> = parseBookmarks(store.get(bookmarkKey(track)))

    suspend fun add(
        track: Track,
        seconds: Int,
        label: String,
        nowMs: Long,
    ): List<PodcastBookmark> {
        val next = addBookmark(list(track), seconds, label, nowMs)
        store.set(bookmarkKey(track), bookmarksText(next))
        return next
    }

    suspend fun remove(
        track: Track,
        seconds: Int,
    ): List<PodcastBookmark> {
        val next = removeBookmark(list(track), seconds)
        if (next.isEmpty()) store.remove(bookmarkKey(track)) else store.set(bookmarkKey(track), bookmarksText(next))
        return next
    }

    suspend fun episodeCount(): Int = store.keys(POD_BOOKMARKS_PREFIX).size
}
