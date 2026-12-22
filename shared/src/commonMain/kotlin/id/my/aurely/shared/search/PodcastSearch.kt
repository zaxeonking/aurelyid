package id.my.aurely.shared.search

import id.my.aurely.shared.core.coroutines.launchGuarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.dto.YoutubePodcastEpisodeHitDto
import id.my.aurely.shared.data.remote.YoutubeApi
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.source.ManualPick
import id.my.aurely.shared.domain.source.SourceHit
import id.my.aurely.shared.domain.source.toWanted
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.library.ManualPinStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class PodcastShow(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
)

enum class PodcastPhase { Idle, Searching, List, Loading, Episodes, Error }

data class PodcastSearchState(
    val submitted: String = "",
    val phase: PodcastPhase = PodcastPhase.Idle,
    val shows: List<PodcastShow> = emptyList(),
    val episodeHits: List<Track> = emptyList(),
    val selected: PodcastShow? = null,
    val episodes: List<Track> = emptyList(),
    val recent: List<PodcastShow> = emptyList(),
)

private const val OPEN_BY_NAME_WAIT_MS = 8_000L

const val MAX_RECENT_PODCASTS = 8

fun recentPodcastsWith(
    show: PodcastShow,
    recent: List<PodcastShow>,
): List<PodcastShow> = (listOf(show) + recent.filter { it.id != show.id }).take(MAX_RECENT_PODCASTS)

const val PODCAST_RECENT_KEY = "mv:podcastRecent:v1"

class PodcastRecentStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): List<PodcastShow> = parse(store.get(PODCAST_RECENT_KEY))

    suspend fun write(list: List<PodcastShow>) {
        val json =
            buildJsonArray {
                list.forEach { p ->
                    add(
                        buildJsonObject {
                            put("id", p.id)
                            put("title", p.title)
                            put("author", p.author)
                            put("cover", p.coverUrl ?: "")
                        },
                    )
                }
            }
        store.set(PODCAST_RECENT_KEY, json.toString())
    }

    companion object {
        fun parse(raw: String?): List<PodcastShow> {
            if (raw == null) return emptyList()
            val array =
                try {
                    Json.parseToJsonElement(raw) as? JsonArray
                } catch (_: Exception) {
                    null
                } ?: return emptyList()
            val out = ArrayList<PodcastShow>()
            for (item in array) {
                val o = item as? JsonObject ?: continue
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val title = (o["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val author = (o["author"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
                val cover = (o["cover"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }
                out += PodcastShow(id, title, author, cover)
                if (out.size >= MAX_RECENT_PODCASTS) break
            }
            return out
        }
    }
}

const val PODCAST_TRACK_PREFIX = "ytpod:"

const val PODCAST_APPLE_ID_MARK = "apple."

fun Track.podcastVideoId(): String? =
    id.value
        .takeIf { it.startsWith(PODCAST_TRACK_PREFIX) }
        ?.removePrefix(PODCAST_TRACK_PREFIX)
        ?.takeUnless { it.startsWith(PODCAST_APPLE_ID_MARK) }

const val PODCAST_EPISODE_HIT_LIMIT = 10

fun rankPodcastShows(
    query: String,
    shows: List<PodcastShow>,
): List<PodcastShow> {
    val needle = normalizeSearchText(query)
    if (needle.isEmpty()) return shows
    val byTitle = mutableListOf<PodcastShow>()
    val byAuthor = mutableListOf<PodcastShow>()
    val rest = mutableListOf<PodcastShow>()
    for (show in shows) {
        when {
            normalizeSearchText(show.title).contains(needle) -> byTitle += show
            normalizeSearchText(show.author).contains(needle) -> byAuthor += show
            else -> rest += show
        }
    }
    return byTitle + byAuthor + rest
}

internal fun YoutubePodcastEpisodeHitDto.toTrack(): Track =
    Track(
        id = TrackId("$PODCAST_TRACK_PREFIX$videoId"),
        title = title,
        artistText = showName,
        album = showName,
        durationSeconds = durationSec?.toInt(),
        coverUrl = cover.ifEmpty { null },
        externalUrl = "https://music.youtube.com/watch?v=$videoId",
        isrc = null,
    )

interface PodcastSearchSource {
    suspend fun searchShows(query: String): AppResult<List<PodcastShow>>

    suspend fun searchEpisodes(query: String): AppResult<List<Track>>

    suspend fun episodes(show: PodcastShow): AppResult<List<Track>>
}

class YoutubePodcastSearchSource(
    private val api: YoutubeApi,
) : PodcastSearchSource {
    override suspend fun searchShows(query: String): AppResult<List<PodcastShow>> =
        api.searchPodcasts(query).map { hits ->
            hits.map { PodcastShow(it.browseId, it.title, it.author, it.cover.ifEmpty { null }) }
        }

    override suspend fun searchEpisodes(query: String): AppResult<List<Track>> =
        api.searchPodcastEpisodes(query).map { hits -> hits.map { it.toTrack() } }

    override suspend fun episodes(show: PodcastShow): AppResult<List<Track>> =
        api.podcastEpisodes(show.id).map { eps ->
            eps.map { e ->
                Track(
                    id = TrackId("$PODCAST_TRACK_PREFIX${e.videoId}"),
                    title = e.title,
                    artistText = show.title,
                    album = show.title,
                    durationSeconds = e.durationSec?.toInt(),
                    coverUrl = e.cover.ifEmpty { null } ?: show.coverUrl,
                    externalUrl = "https://music.youtube.com/watch?v=${e.videoId}",
                    isrc = null,
                )
            }
        }
}

class PodcastSearchRunner(
    private val scope: CoroutineScope,
    private val source: PodcastSearchSource,
    private val pins: ManualPinStore,
    clock: Clock,
    private val logger: Logger,
    private val recentStore: PodcastRecentStore? = null,
) {
    private val mutable = MutableStateFlow(PodcastSearchState())
    private val recentLock = Mutex()
    val state: StateFlow<PodcastSearchState> = mutable.asStateFlow()

    private val showsCache = TtlCache<List<PodcastShow>>(clock)
    private val episodesCache = TtlCache<List<Track>>(clock)
    private val hitsCache = TtlCache<List<Track>>(clock)
    private var searchJob: Job? = null
    private var hitsJob: Job? = null
    private var episodesJob: Job? = null
    private var searchGen = 0
    private var episodesGen = 0

    fun search(query: String) {
        episodesGen++
        episodesJob?.cancel()
        episodesJob = null
        searchGen++
        searchJob?.cancel()
        hitsJob?.cancel()
        hitsJob = null
        val key = normalizeSearchText(query)
        val cached = showsCache.get(key)
        val cachedHits = hitsCache.get(key)
        mutable.update {
            it.copy(
                submitted = query,
                phase = if (cached != null) PodcastPhase.List else PodcastPhase.Searching,
                shows = cached.orEmpty(),
                episodeHits = cachedHits.orEmpty(),
                selected = null,
                episodes = emptyList(),
            )
        }
        val gen = searchGen
        if (cachedHits == null) searchEpisodeHits(query, key, gen)
        if (cached != null) return
        searchJob =
            scope.launchGuarded(logger, onError = { if (gen == searchGen) fail() }) {
                when (val r = source.searchShows(query)) {
                    is Outcome.Ok -> {
                        if (gen != searchGen) return@launchGuarded
                        val ranked = rankPodcastShows(query, r.value)
                        if (ranked.isNotEmpty()) showsCache.put(key, ranked)
                        mutable.update { it.copy(shows = ranked, phase = PodcastPhase.List) }
                    }
                    is Outcome.Err -> if (gen == searchGen && r.error != MvError.Cancelled) fail()
                }
            }
    }

    fun openByName(name: String) {
        search(name)
        val key = normalizeSearchText(name)
        if (key.isEmpty()) return
        scope.launchGuarded(logger) {
            val ready =
                withTimeoutOrNull(OPEN_BY_NAME_WAIT_MS) {
                    state.first { it.submitted == name && (it.phase == PodcastPhase.List || it.phase == PodcastPhase.Error) }
                } ?: return@launchGuarded
            if (ready.phase != PodcastPhase.List || ready.selected != null) return@launchGuarded
            val show =
                ready.shows.firstOrNull { normalizeSearchText(it.title) == key }
                    ?: ready.shows.firstOrNull { normalizeSearchText(it.author) == key }
                    ?: ready.shows.firstOrNull { normalizeSearchText(it.title).contains(key) }
                    ?: return@launchGuarded
            if (mutable.value.submitted == name && mutable.value.selected == null) open(show)
        }
    }

    private fun searchEpisodeHits(
        query: String,
        key: String,
        gen: Int,
    ) {
        hitsJob =
            scope.launchGuarded(logger) {
                when (val r = source.searchEpisodes(query)) {
                    is Outcome.Ok -> {
                        if (gen != searchGen) return@launchGuarded
                        val hits = r.value.take(PODCAST_EPISODE_HIT_LIMIT)
                        hitsCache.put(key, hits)
                        mutable.update { it.copy(episodeHits = hits) }
                    }
                    is Outcome.Err -> if (r.error != MvError.Cancelled) logger.warn("Podcast episode search failed")
                }
            }
    }

    fun loadRecent() {
        val store = recentStore ?: return
        scope.launchGuarded(logger) {
            val saved = store.read()
            mutable.update { if (it.recent.isEmpty()) it.copy(recent = saved) else it }
        }
    }

    fun clearRecent() {
        mutable.update { it.copy(recent = emptyList()) }
        persistRecent()
    }

    private fun persistRecent() {
        val store = recentStore ?: return
        scope.launchGuarded(logger) { recentLock.withLock { store.write(mutable.value.recent) } }
    }

    fun open(show: PodcastShow) {
        episodesGen++
        episodesJob?.cancel()
        val cached = episodesCache.get(show.id)
        mutable.update {
            it.copy(
                recent = recentPodcastsWith(show, it.recent),
                selected = show,
                episodes = cached.orEmpty(),
                phase = if (cached != null) PodcastPhase.Episodes else PodcastPhase.Loading,
            )
        }
        persistRecent()
        if (cached != null) return
        val gen = episodesGen
        episodesJob =
            scope.launchGuarded(logger, onError = { if (gen == episodesGen) fail() }) {
                when (val r = source.episodes(show)) {
                    is Outcome.Ok -> {
                        if (gen != episodesGen) return@launchGuarded
                        if (r.value.isNotEmpty()) episodesCache.put(show.id, r.value)
                        mutable.update { it.copy(episodes = r.value, phase = PodcastPhase.Episodes) }
                    }
                    is Outcome.Err -> if (gen == episodesGen && r.error != MvError.Cancelled) fail()
                }
            }
    }

    private fun fail() = mutable.update { it.copy(phase = PodcastPhase.Error) }

    fun back() {
        episodesGen++
        episodesJob?.cancel()
        episodesJob = null
        mutable.update {
            it.copy(
                selected = null,
                episodes = emptyList(),
                phase = if (it.submitted.isNotEmpty()) PodcastPhase.List else PodcastPhase.Idle,
            )
        }
    }

    fun retry() {
        val s = mutable.value
        val selected = s.selected
        if (selected != null) open(selected) else if (s.submitted.isNotEmpty()) search(s.submitted)
    }

    fun clear() {
        searchGen++
        episodesGen++
        searchJob?.cancel()
        hitsJob?.cancel()
        episodesJob?.cancel()
        searchJob = null
        hitsJob = null
        episodesJob = null
        mutable.update { PodcastSearchState(recent = it.recent) }
    }

    suspend fun pinVideo(
        track: Track,
        videoId: String,
    ) {
        val hit = SourceHit(videoId, track.title, track.artistText, track.album, track.durationSeconds?.toDouble(), track.coverUrl.orEmpty())
        try {
            pins.pin(track.toWanted(), ManualPick("ytvideo", "YouTube", hit))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Video pin failed")
        }
    }

    suspend fun pinEpisodes(tracks: List<Track>) {
        for (t in tracks) {
            val videoId = t.podcastVideoId()
            val appleId = t.id.value.removePrefix(PODCAST_TRACK_PREFIX).takeIf { it.startsWith(PODCAST_APPLE_ID_MARK) }?.removePrefix(PODCAST_APPLE_ID_MARK)
            val pick =
                when {
                    videoId != null ->
                        ManualPick("ytmusic", "YouTube Music", SourceHit(videoId, t.title, t.artistText, t.album, t.durationSeconds?.toDouble(), t.coverUrl.orEmpty()))
                    !appleId.isNullOrBlank() ->
                        ManualPick("applepodcast", "Apple Podcasts", SourceHit(appleId, t.title, t.artistText, t.album, t.durationSeconds?.toDouble(), t.coverUrl.orEmpty()))
                    else -> continue
                }
            try {
                pins.pin(t.toWanted(), pick)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Podcast episode pin failed")
            }
        }
    }
}
