package id.my.aurely.shared.library

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.PodcastSearchSource
import id.my.aurely.shared.search.PodcastShow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

const val PODCAST_FOLLOWS_KEY = "mv:podcastFollows:v1"

const val MAX_PODCAST_FOLLOWS = Int.MAX_VALUE

const val MAX_SEEN_PER_FOLLOW = 600

data class PodcastFollow(
    val playlistId: String,
    val showId: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val seen: List<String> = emptyList(),
) {
    fun toShow(): PodcastShow = PodcastShow(showId, title, author, coverUrl)
}

fun parsePodcastFollows(raw: String?): List<PodcastFollow> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    val out = LinkedHashMap<String, PodcastFollow>()
    for (item in array) {
        val o = item as? JsonObject ?: continue
        fun str(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val playlistId = str("playlistId")?.takeIf { it.isNotEmpty() } ?: continue
        val showId = str("showId")?.takeIf { it.isNotEmpty() } ?: continue
        val seen =
            (o["seen"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                .orEmpty()
        out.getOrPut(playlistId) {
            PodcastFollow(
                playlistId = playlistId,
                showId = showId,
                title = str("title").orEmpty(),
                author = str("author").orEmpty(),
                coverUrl = str("coverUrl")?.takeIf { it.isNotEmpty() },
                seen = seen.takeLast(MAX_SEEN_PER_FOLLOW),
            )
        }
        if (out.size >= MAX_PODCAST_FOLLOWS) break
    }
    return out.values.toList()
}

fun encodePodcastFollows(follows: List<PodcastFollow>): String =
    buildJsonArray {
        for (f in follows) {
            add(
                buildJsonObject {
                    put("playlistId", f.playlistId)
                    put("showId", f.showId)
                    put("title", f.title)
                    put("author", f.author)
                    f.coverUrl?.let { put("coverUrl", it) }
                    put("seen", buildJsonArray { f.seen.takeLast(MAX_SEEN_PER_FOLLOW).forEach { add(JsonPrimitive(it)) } })
                },
            )
        }
    }.toString()

class PodcastFollowStore(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    suspend fun read(): List<PodcastFollow> = parsePodcastFollows(store.get(PODCAST_FOLLOWS_KEY))

    suspend fun follow(
        playlistId: String,
        show: PodcastShow,
        episodes: List<Track>,
    ) = update { list ->
        val entry =
            PodcastFollow(
                playlistId = playlistId,
                showId = show.id,
                title = show.title,
                author = show.author,
                coverUrl = show.coverUrl,
                seen = episodes.map { trackIdentity(it) }.takeLast(MAX_SEEN_PER_FOLLOW),
            )
        (list.filterNot { it.playlistId == playlistId } + entry).takeLast(MAX_PODCAST_FOLLOWS)
    }

    suspend fun unfollow(playlistId: String) = update { list -> list.filterNot { it.playlistId == playlistId } }

    suspend fun replaceSeen(
        playlistId: String,
        seen: List<String>,
    ) = update { list -> list.map { if (it.playlistId == playlistId) it.copy(seen = seen.takeLast(MAX_SEEN_PER_FOLLOW)) else it } }

    suspend fun isFollowed(playlistId: String): Boolean = read().any { it.playlistId == playlistId }

    private suspend fun update(transform: (List<PodcastFollow>) -> List<PodcastFollow>) {
        lock.withLock {
            try {
                store.set(PODCAST_FOLLOWS_KEY, encodePodcastFollows(transform(read())))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
}

fun planPodcastUpdate(
    existing: List<Track>,
    seen: Collection<String>,
    fetched: List<Track>,
): List<Track> {
    val known = HashSet<String>(seen)
    for (t in existing) known.add(trackIdentity(t))
    val fresh = ArrayList<Track>()
    for (t in fetched) if (known.add(trackIdentity(t))) fresh.add(t)
    return fresh
}

data class PodcastUpdateSummary(
    val added: Int = 0,
    val updatedShows: List<String> = emptyList(),
    val failed: Int = 0,
)

enum class PodcastUpdateStatus { Updated, UpToDate, NotFound, Failed }

data class PodcastUpdateOne(
    val status: PodcastUpdateStatus,
    val added: Int = 0,
)

class PodcastAutoUpdater(
    private val source: PodcastSearchSource,
    private val mine: UserPlaylistRepository,
    private val follows: PodcastFollowStore,
) {
    private val running = Mutex()

    private suspend fun fetchEpisodes(show: PodcastShow): List<Track>? =
        try {
            (source.episodes(show) as? Outcome.Ok)?.value
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private suspend fun applyFetched(
        follow: PodcastFollow,
        playlist: UserPlaylist,
        fetched: List<Track>,
    ): Int? {
        val fresh = planPodcastUpdate(playlist.tracks, follow.seen, fetched)
        val seenNow = (follow.seen + fetched.map { trackIdentity(it) }).distinct()
        if (fresh.isEmpty()) {
            if (seenNow.size != follow.seen.size) follows.replaceSeen(follow.playlistId, seenNow)
            return 0
        }
        val before = playlist.tracks.size
        val result = mine.addTracks(follow.playlistId, fresh)
        if (result !is Outcome.Ok) return null
        val n = result.value.added
        for (i in 0 until n) mine.moveTrack(follow.playlistId, before + i, i)
        follows.replaceSeen(follow.playlistId, seenNow)
        return n
    }

    suspend fun updateAll(): PodcastUpdateSummary {
        if (!running.tryLock()) return PodcastUpdateSummary()
        try {
            var added = 0
            var failed = 0
            val shows = ArrayList<String>()
            for (follow in follows.read()) {
                val playlist = mine.playlists().first().firstOrNull { it.id == follow.playlistId }
                if (playlist == null) {
                    follows.unfollow(follow.playlistId)
                    continue
                }
                val fetched = fetchEpisodes(follow.toShow())
                if (fetched.isNullOrEmpty()) {
                    failed++
                    continue
                }
                val n = applyFetched(follow, playlist, fetched)
                if (n == null) {
                    failed++
                    continue
                }
                if (n > 0) {
                    added += n
                    shows += follow.title
                }
            }
            return PodcastUpdateSummary(added, shows, failed)
        } finally {
            running.unlock()
        }
    }

    suspend fun updateOne(playlistId: String): PodcastUpdateOne {
        running.withLock {
            val playlist = mine.playlists().first().firstOrNull { it.id == playlistId } ?: return PodcastUpdateOne(PodcastUpdateStatus.NotFound)
            var follow = follows.read().firstOrNull { it.playlistId == playlistId }
            var fetched: List<Track>?
            if (follow != null) {
                fetched = fetchEpisodes(follow.toShow())
            } else {
                val name = playlist.name.trim().lowercase()
                val shows =
                    try {
                        (source.searchShows(playlist.name.trim()) as? Outcome.Ok)?.value
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: return PodcastUpdateOne(PodcastUpdateStatus.Failed)
                val show = shows.firstOrNull { it.title.trim().lowercase() == name } ?: return PodcastUpdateOne(PodcastUpdateStatus.NotFound)
                fetched = fetchEpisodes(show)
                if (fetched.isNullOrEmpty()) return PodcastUpdateOne(PodcastUpdateStatus.Failed)
                val have = playlist.tracks.mapTo(HashSet()) { trackIdentity(it) }
                val firstKnown = fetched.indexOfFirst { trackIdentity(it) in have }
                if (firstKnown < 0 && playlist.tracks.isNotEmpty()) return PodcastUpdateOne(PodcastUpdateStatus.NotFound)
                val seenEpisodes = fetched.drop(maxOf(firstKnown, 0)) + playlist.tracks
                follows.follow(playlistId, show, seenEpisodes)
                follow = follows.read().firstOrNull { it.playlistId == playlistId } ?: return PodcastUpdateOne(PodcastUpdateStatus.Failed)
            }
            if (fetched.isNullOrEmpty()) return PodcastUpdateOne(PodcastUpdateStatus.Failed)
            val n = applyFetched(follow!!, playlist, fetched) ?: return PodcastUpdateOne(PodcastUpdateStatus.Failed)
            return PodcastUpdateOne(if (n > 0) PodcastUpdateStatus.Updated else PodcastUpdateStatus.UpToDate, n)
        }
    }
}
