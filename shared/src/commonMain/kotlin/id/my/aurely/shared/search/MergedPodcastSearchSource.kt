package id.my.aurely.shared.search

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.data.dto.ItunesRowDto
import id.my.aurely.shared.data.remote.ItunesApi
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

const val APPLE_SHOW_ID_PREFIX = "apple:"

private const val SAME_EPISODE_MAX_GAP_S = 90

private const val SAME_EPISODE_MIN_LEN = 12

class MergedPodcastSearchSource(
    private val primary: PodcastSearchSource,
    private val apple: ItunesApi,
    private val storefronts: List<String> = listOf("us", "id"),
) : PodcastSearchSource {
    private val appleShowIds = MutableStateFlow<Map<String, String>>(emptyMap())

    override suspend fun searchShows(query: String): AppResult<List<PodcastShow>> =
        coroutineScope {
            val yt = async { primary.searchShows(query) }
            val ap = async { appleRows { apple.searchPodcastRows(query, it) } }
            val ytRes = yt.await()
            val apRes = ap.await()
            if (ytRes.isCancelled() || apRes.isCancelled()) return@coroutineScope Outcome.Err(MvError.Cancelled)
            val appleRowsOk = (apRes as? Outcome.Ok)?.value.orEmpty()
            val merged = mergeShows((ytRes as? Outcome.Ok)?.value.orEmpty(), appleRowsOk)
            appleShowIds.update { it + merged.appleIds }
            when {
                ytRes is Outcome.Ok || apRes is Outcome.Ok -> Outcome.Ok(merged.shows)
                else -> ytRes
            }
        }

    override suspend fun searchEpisodes(query: String): AppResult<List<Track>> =
        coroutineScope {
            val yt = async { primary.searchEpisodes(query) }
            val ap = async { appleRows { apple.searchPodcastEpisodeRows(query, it) } }
            val ytRes = yt.await()
            val apRes = ap.await()
            if (ytRes.isCancelled() || apRes.isCancelled()) return@coroutineScope Outcome.Err(MvError.Cancelled)
            when {
                ytRes is Outcome.Ok || apRes is Outcome.Ok ->
                    Outcome.Ok(
                        mergeEpisodes(
                            (ytRes as? Outcome.Ok)?.value.orEmpty(),
                            (apRes as? Outcome.Ok)?.value.orEmpty().mapNotNull { it.toAppleEpisode(null) },
                        ),
                    )
                else -> ytRes
            }
        }

    override suspend fun episodes(show: PodcastShow): AppResult<List<Track>> =
        coroutineScope {
            val appleOnly = show.id.startsWith(APPLE_SHOW_ID_PREFIX)
            val appleId = if (appleOnly) show.id.removePrefix(APPLE_SHOW_ID_PREFIX) else appleShowIds.value[normalizeSearchText(show.title)]
            val yt = if (appleOnly) null else async { primary.episodes(show) }
            val ap =
                appleId?.let { id ->
                    async { appleRows { apple.podcastEpisodeRows(id, it) } }
                }
            val ytRes = yt?.await()
            val apRes = ap?.await()
            if (ytRes.isCancelled() || apRes.isCancelled()) return@coroutineScope Outcome.Err(MvError.Cancelled)
            val ytList = (ytRes as? Outcome.Ok)?.value.orEmpty()
            val apList =
                (apRes as? Outcome.Ok)?.value.orEmpty()
                    .filter { it.trackId != null && it.collectionId == appleId }
                    .mapNotNull { it.toAppleEpisode(show) }
            when {
                ytRes is Outcome.Ok || apRes is Outcome.Ok -> Outcome.Ok(mergeEpisodes(ytList, apList))
                ytRes != null -> ytRes
                else -> (apRes as? Outcome.Err) ?: Outcome.Err(MvError.BadResponse("no_source"))
            }
        }

    private suspend fun appleRows(call: suspend (country: String) -> AppResult<List<ItunesRowDto>>): AppResult<List<ItunesRowDto>> =
        coroutineScope {
            val results = storefronts.map { async { call(it) } }.map { it.await() }
            if (results.any { it.isCancelled() }) return@coroutineScope Outcome.Err(MvError.Cancelled)
            val rows = results.mapNotNull { (it as? Outcome.Ok)?.value }
            if (rows.isNotEmpty()) Outcome.Ok(rows.flatten()) else results.firstOrNull() ?: Outcome.Ok(emptyList())
        }
}

private fun AppResult<*>?.isCancelled(): Boolean = this is Outcome.Err && this.error == MvError.Cancelled

internal class MergedShows(
    val shows: List<PodcastShow>,
    val appleIds: Map<String, String>,
)

internal fun mergeShows(
    youtube: List<PodcastShow>,
    appleRows: List<ItunesRowDto>,
): MergedShows {
    val appleByKey = LinkedHashMap<String, ItunesRowDto>()
    for (row in appleRows) {
        val name = row.collectionName?.takeIf { it.isNotBlank() } ?: continue
        if (row.collectionId.isNullOrBlank()) continue
        appleByKey.putIfAbsent(normalizeSearchText(name), row)
    }
    val ids = LinkedHashMap<String, String>()
    val used = HashSet<String>()
    val shows = ArrayList<PodcastShow>()
    for (show in youtube) {
        val key = normalizeSearchText(show.title)
        val match = appleByKey[key]
        if (match == null) {
            shows += show
            continue
        }
        used += key
        ids[key] = match.collectionId.orEmpty()
        shows +=
            show.copy(
                author = show.author.ifBlank { match.artistName.orEmpty() },
                coverUrl = show.coverUrl ?: (match.artworkUrl600 ?: match.artworkUrl100)?.ifBlank { null },
            )
    }
    for ((key, row) in appleByKey) {
        if (key in used) continue
        val cid = row.collectionId.orEmpty()
        ids[key] = cid
        shows +=
            PodcastShow(
                id = "$APPLE_SHOW_ID_PREFIX$cid",
                title = row.collectionName.orEmpty(),
                author = row.artistName.orEmpty(),
                coverUrl = (row.artworkUrl600 ?: row.artworkUrl100)?.ifBlank { null },
            )
    }
    return MergedShows(shows, ids)
}

internal fun ItunesRowDto.toAppleEpisode(show: PodcastShow?): Track? {
    val id = trackId?.takeIf { it.isNotBlank() } ?: return null
    val title = trackName?.takeIf { it.isNotBlank() } ?: return null
    if (episodeUrl.isNullOrBlank()) return null
    val showName = collectionName?.takeIf { it.isNotBlank() } ?: show?.title ?: artistName.orEmpty()
    return Track(
        id = TrackId("$PODCAST_TRACK_PREFIX$PODCAST_APPLE_ID_MARK$id"),
        title = title,
        artistText = showName,
        album = showName,
        durationSeconds = trackTimeMillis?.takeIf { it > 0 }?.let { (it / 1000.0).toInt() },
        coverUrl = (artworkUrl600 ?: artworkUrl100)?.ifBlank { null } ?: show?.coverUrl,
        externalUrl = trackViewUrl,
        isrc = null,
    )
}

internal fun sameEpisode(
    a: Track,
    b: Track,
): Boolean {
    val ka = normalizeSearchText(a.title)
    val kb = normalizeSearchText(b.title)
    if (ka.isEmpty() || kb.isEmpty()) return false
    val showA = normalizeSearchText(a.artistText)
    val showB = normalizeSearchText(b.artistText)
    if (showA.isNotEmpty() && showB.isNotEmpty() && !(showA == showB || showA.contains(showB) || showB.contains(showA))) return false
    val da = a.durationSeconds
    val db = b.durationSeconds
    val durationClose = da == null || db == null || abs(da - db) <= SAME_EPISODE_MAX_GAP_S
    if (ka == kb) return true
    return durationClose && minOf(ka.length, kb.length) >= SAME_EPISODE_MIN_LEN && (ka.contains(kb) || kb.contains(ka))
}

internal fun mergeEpisodes(
    youtube: List<Track>,
    apple: List<Track>,
): List<Track> {
    val result = ArrayList<Track>()
    val remainingApple = apple.toMutableList()
    for (yt in youtube) {
        if (result.any { sameEpisode(it, yt) && it.id == yt.id }) continue
        val index = remainingApple.indexOfFirst { sameEpisode(yt, it) }
        if (index < 0) {
            result += yt
            continue
        }
        val ap = remainingApple.removeAt(index)
        result +=
            yt.copy(
                coverUrl = yt.coverUrl ?: ap.coverUrl,
                durationSeconds = yt.durationSeconds ?: ap.durationSeconds,
            )
    }
    for (ap in remainingApple) {
        if (result.none { sameEpisode(it, ap) }) result += ap
    }
    return result
}
