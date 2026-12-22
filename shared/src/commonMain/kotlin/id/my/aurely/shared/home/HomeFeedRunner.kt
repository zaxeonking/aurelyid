package id.my.aurely.shared.home

import id.my.aurely.shared.core.coroutines.launchGuarded
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.isLikedId
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.player.SimilarTrackSource
import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.track.Track
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private const val SEEDS_FROM_ARTISTS = 2
private const val SEEDS_FROM_HISTORY = 3
private const val MAX_SEEDS = 3
private const val FAV_RESOLVE_RETRIES = 2
private const val FAV_RESOLVE_RETRY_MS = 1_500L
private const val GENRE_SECTION_MIN_TRACKS = 4
private const val GENRE_SECTION_SUBTITLE = "Based on what you play most"

const val QUICK_PICKS_SECTION_ID = "quick-picks"
const val QUICK_PICKS_MIN_TO_SHOW = 5
private const val QUICK_PICKS_TITLE = "Quick picks"
private const val QUICK_PICKS_SUBTITLE = "Based on what you’ve been playing"

private const val CHART_SECTION_TITLE = "Top songs for you"
private const val CHART_SECTION_SUBTITLE = "Trending now"

data class HomeFeed(
    val favPlaylists: List<FavPlaylist>,
    val favArtists: List<FavArtist>,
    val sections: List<RecSection>,
    val replay: List<Track>,
    val taste: TasteProfile = TasteProfile.EMPTY,
    val forgotten: List<Track> = emptyList(),
    val ready: Boolean = true,
    val quickLoading: Boolean = false,
    val surprise: List<Track> = emptyList(),
)

data class HomeInputs(
    val recent: List<RecentPlay>,
    val saved: List<SavedPlaylist>,
    val mine: List<UserPlaylist>,
    val playLog: List<PlayLogEntry>,
    val searchHistory: List<String>,
    val signals: ListenSignals = ListenSignals.EMPTY,
    val blockedKeys: Set<String> = emptySet(),
    val playTimes: List<PlayTimeEntry> = emptyList(),
    val episodeIdentities: Set<String> = emptySet(),
)

private data class Parts(
    val enabled: Boolean = false,
    val favPlaylists: List<FavPlaylist> = emptyList(),
    val replay: List<Track> = emptyList(),
    val top: List<TopArtist> = emptyList(),
    val hits: Map<String, Artist?> = emptyMap(),
    val podcasts: Map<String, String?> = emptyMap(),
    val sections: List<RecSection> = emptyList(),
    val recLoading: Boolean = true,
    val taste: TasteProfile = TasteProfile.EMPTY,
    val genreSections: List<RecSection> = emptyList(),
    val forgotten: List<Track> = emptyList(),
    val quick: RecSection? = null,
    val loading: Boolean = true,
    val quickLoading: Boolean = false,
    val surpriseHistory: List<Track> = emptyList(),
    val blockedKeys: Set<String> = emptySet(),
)

class HomeFeedRunner(
    private val scope: CoroutineScope,
    private val service: HomeFeedService,
    private val clock: Clock,
    private val logger: Logger,
    private val similar: SimilarTrackSource? = null,
    private val quickCache: QuickPicksCache? = null,
    private val sectionRadio: SimilarTrackSource? = null,
    private val recCache: RecSectionsCache? = null,
    private val genreCache: RecSectionsCache? = null,
) {
    private val parts = MutableStateFlow(Parts())
    private val jobs = ArrayList<Job>()

    val feed: Flow<HomeFeed> = parts.map { assemble(it) }

    val current: HomeFeed get() = assemble(parts.value)

    @kotlin.concurrent.Volatile
    private var loadedAt: Long? = null

    private var epoch = 0

    fun refreshQuiet(inputs: HomeInputs) {
        if (parts.value.loading) return
        val mine = epoch
        val now = clock.nowMs()
        val forgotten = forgottenFavorites(inputs.playLog, inputs.playTimes, now)
        val replay = replayCandidates(inputs.playLog, now)
        val history = surpriseHistory(inputs.playLog, inputs.playTimes, forgotten, now)
        parts.update {
            if (it.forgotten == forgotten && it.replay == replay && it.surpriseHistory == history && it.blockedKeys == inputs.blockedKeys) {
                it
            } else {
                it.copy(forgotten = forgotten, replay = replay, surpriseHistory = history, blockedKeys = inputs.blockedKeys)
            }
        }
        scope.launchGuarded(logger, onError = {}) { loadQuick(inputs, now, silent = true, stillValid = { epoch == mine }) }
    }

    fun isFresh(maxAgeMs: Long): Boolean {
        val at = loadedAt ?: return false
        val age = clock.nowMs() - at
        return !parts.value.loading && age in 0 until maxAgeMs
    }

    fun start(inputs: HomeInputs) {
        cancelJobs()
        loadedAt = null
        epoch++
        val now = clock.nowMs()
        val base = buildTasteProfile(
                inputs.playLog,
                inputs.searchHistory,
                inputs.recent,
                now,
                inputs.signals,
                inputs.mine.firstOrNull { isLikedId(it.id) }?.tracks.orEmpty(),
            )
        val top = if (base.isWarm) base.topArtists(inputs.playLog) else topArtistsOf(inputs.playLog, HOME_TOP_ARTISTS)
        val forgotten = forgottenFavorites(inputs.playLog, inputs.playTimes, now)
        parts.value =
            Parts(
                enabled = true,
                favPlaylists = favoritePlaylists(inputs.recent, inputs.saved, inputs.mine),
                replay = replayCandidates(inputs.playLog, now),
                top = top,
                podcasts = podcastArtistsOf(inputs.playLog, inputs.episodeIdentities).filterKeys { name -> top.any { it.name == name } },
                taste = base,
                forgotten = forgotten,
                surpriseHistory = surpriseHistory(inputs.playLog, inputs.playTimes, forgotten, now),
                blockedKeys = inputs.blockedKeys,
            )
        jobs += launchJob(onError = {}) { resolveFavorites(top) }
        jobs += launchJob(onError = { parts.update { it.copy(recLoading = false) } }) {
            recommend(top.map { it.name }.filter { it !in parts.value.podcasts }, inputs.searchHistory, inputs.playLog)
        }
        jobs += launchJob(onError = {}) { resolveTaste(base, inputs) }
        jobs += launchJob(onError = { parts.update { it.copy(quickLoading = false) } }) { loadQuick(inputs, now) }
        val work = jobs.toList()
        jobs += launchJob(onError = {}) {
            work.joinAll()
            parts.update { it.copy(loading = false) }
            loadedAt = clock.nowMs()
        }
    }

    fun updateLibrary(
        recent: List<RecentPlay>,
        saved: List<SavedPlaylist>,
        mine: List<UserPlaylist>,
    ) {
        val favs = favoritePlaylists(recent, saved, mine)
        parts.update { if (it.favPlaylists == favs) it else it.copy(favPlaylists = favs) }
    }

    fun stop() {
        cancelJobs()
        parts.update { it.copy(enabled = false) }
    }

    private fun launchJob(
        onError: () -> Unit,
        block: suspend () -> Unit,
    ): Job = scope.launchGuarded(logger, onError = { onError() }) { block() }

    private fun cancelJobs() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    private suspend fun resolveFavorites(top: List<TopArtist>) {
        val podcastNames = parts.value.podcasts.keys
        var pending = top.filter { it.name !in podcastNames }
        for (round in 0..FAV_RESOLVE_RETRIES) {
            if (pending.isEmpty()) return
            if (round > 0) delay(FAV_RESOLVE_RETRY_MS * round)
            val missed = ArrayList<TopArtist>()
            for (item in pending) {
                val hit = service.resolveArtistByName(item.name)
                val matched = hit?.takeIf { sameArtist(it.name, item.name) }
                if (matched == null) missed += item
                if (matched != null || round == 0) {
                    parts.update { it.copy(hits = it.hits + (item.name to matched)) }
                }
            }
            pending = missed
        }
    }

    private suspend fun recommend(
        names: List<String>,
        searchHistory: List<String>,
        playLog: List<PlayLogEntry>,
    ) {
        val blocked = parts.value.blockedKeys
        val cachedSections =
            recCache?.read(clock.nowMs()).orEmpty().mapNotNull { s ->
                s.copy(tracks = s.tracks.filterNot { radioTrackKey(it) in blocked }).takeIf { it.tracks.isNotEmpty() }
            }
        val progressive = cachedSections.isEmpty()
        parts.update { it.copy(sections = cachedSections, recLoading = true) }
        val seeds = ArrayList<Pair<Artist, String>>()
        val seen = HashSet<String>()
        for (name in names.take(SEEDS_FROM_ARTISTS)) {
            val hit = service.resolveArtistByName(name)
            if (hit != null && sameArtist(hit.name, name) && seen.add(hit.id)) {
                seeds += hit to "Because you often listen to ${hit.name}"
            }
        }
        for (query in searchHistory.take(SEEDS_FROM_HISTORY)) {
            if (seeds.size >= MAX_SEEDS) break
            val hit = service.resolveArtistByQuery(query)
            if (hit != null && seen.add(hit.id)) seeds += hit to "Because you searched for “$query”"
        }
        if (seeds.isEmpty()) {
            val chart = service.chartTracks()
            val section =
                if (chart.isNullOrEmpty()) {
                    emptyList()
                } else {
                    listOf(RecSection(CHART_SECTION_ID, CHART_SECTION_TITLE, CHART_SECTION_SUBTITLE, chart))
                }
            if (section.isNotEmpty() || progressive) {
                parts.update { it.copy(sections = section, recLoading = false) }
                recCache?.write(clock.nowMs(), section)
            } else {
                parts.update { it.copy(recLoading = false) }
            }
            return
        }
        val fresh = ArrayList<RecSection>()
        for ((artist, title) in seeds) {
            val seed =
                playLog
                    .filter { sameArtist(it.track.artistText.substringBefore(','), artist.name) }
                    .maxByOrNull { it.at }
                    ?.track
                    ?: if (sectionRadio != null) service.artistRadio(artist.id)?.firstOrNull() else null
            val radio = sectionRadio
            val tracks =
                if (radio != null && seed != null) {
                    radio.similarTo(seed).ifEmpty { service.artistRadio(artist.id).orEmpty() }
                } else {
                    service.artistRadio(artist.id)
                }
            if (!tracks.isNullOrEmpty()) {
                fresh += RecSection("radio-${artist.id}", title, null, tracks)
                if (progressive) parts.update { it.copy(sections = fresh.toList()) }
            }
        }
        if (fresh.isNotEmpty()) {
            parts.update { it.copy(sections = fresh.toList(), recLoading = false) }
            recCache?.write(clock.nowMs(), fresh)
        } else {
            parts.update { it.copy(recLoading = false) }
        }
    }

    private suspend fun resolveTaste(
        base: TasteProfile,
        inputs: HomeInputs,
    ) {
        if (!base.isWarm) return
        val cachedGenres =
            genreCache?.read(clock.nowMs()).orEmpty().mapNotNull { s ->
                s.copy(tracks = s.tracks.filterNot { radioTrackKey(it) in inputs.blockedKeys }).takeIf { it.tracks.isNotEmpty() }
            }
        if (cachedGenres.isNotEmpty()) parts.update { it.copy(genreSections = cachedGenres) }
        val samples = sampleTitlesByArtist(inputs.playLog)
        val byArtist = LinkedHashMap<String, List<Long>>()
        for (artist in base.artists.take(TASTE_GENRE_ARTISTS)) {
            val title = samples[artist.key] ?: continue
            val ids = service.artistGenreIds(artist.name, title) ?: continue
            byArtist[artist.key] = ids
        }
        val names = service.genres().orEmpty().mapNotNull { g -> g.id.toLongOrNull()?.let { it to g.name } }.toMap()
        val enriched = base.withGenres(byArtist, names)
        if (enriched.genreWeights.isEmpty()) return
        parts.update { it.copy(taste = enriched) }

        val heard = inputs.playLog.mapTo(HashSet()) { recentKey(it.track) }
        val sections = ArrayList<RecSection>()
        for ((id, _) in enriched.topGenres(TASTE_TOP_GENRES)) {
            val name = names[id] ?: continue
            val fresh = service.genreTracks(id.toString())?.filter { recentKey(it) !in heard }.orEmpty()
            if (fresh.size < GENRE_SECTION_MIN_TRACKS) continue
            sections += RecSection("genre-$id", "More $name for you", GENRE_SECTION_SUBTITLE, fresh)
        }
        parts.update { it.copy(genreSections = sections) }
        genreCache?.write(clock.nowMs(), sections)
    }

    private suspend fun loadQuick(
        inputs: HomeInputs,
        now: Long,
        silent: Boolean = false,
        stillValid: () -> Boolean = { true },
    ) {
        val source = similar ?: return
        val seeds = quickPickSeeds(inputs.playLog, inputs.playTimes, now)
        if (seeds.isEmpty()) return
        val blocked = { track: Track -> radioTrackKey(track) in inputs.blockedKeys }
        val heard = seeds.mapTo(HashSet()) { recentKey(it) }
        val fingerprint = quickPicksFingerprint(seeds.map { recentKey(it) }, inputs.blockedKeys)
        val cached = quickCache?.read(now, fingerprint)?.filterNot(blocked)?.takeIf { it.size >= QUICK_PICKS_MIN_TO_SHOW }
        val stale =
            if (cached == null && !silent) {
                quickCache?.readAny()?.filterNot(blocked)?.takeIf { it.size >= QUICK_PICKS_MIN_TO_SHOW }
            } else {
                null
            }
        if (stale != null) {
            if (stillValid()) {
                parts.update {
                    if (it.quick != null) it else it.copy(quick = RecSection(QUICK_PICKS_SECTION_ID, QUICK_PICKS_TITLE, QUICK_PICKS_SUBTITLE, stale))
                }
            }
        } else if (cached == null && !silent) {
            parts.update { it.copy(quickLoading = true) }
        }
        val voted =
            cached
                ?: loadQuickPicks(seeds, source, exclude = blocked, excludeKeys = heard).take(CLASSIC_PICK_COUNT).also {
                    if (it.size >= QUICK_PICKS_MIN_TO_SHOW) quickCache?.write(now, fingerprint, it)
                }
        if (silent && voted.size < QUICK_PICKS_MIN_TO_SHOW) return
        if (stale != null && voted.size < QUICK_PICKS_MIN_TO_SHOW) return
        val picks =
            if (voted.size >= QUICK_PICKS_MIN_TO_SHOW) {
                voted
            } else {
                classicQuickPicks(voted, parts.value.forgotten, Random.Default, exclude = blocked)
            }
        if (!stillValid()) return
        if (!silent) parts.update { it.copy(quickLoading = false) }
        if (picks.size < QUICK_PICKS_MIN_TO_SHOW) return
        parts.update {
            if (silent && it.quick?.tracks == picks) it else it.copy(quick = RecSection(QUICK_PICKS_SECTION_ID, QUICK_PICKS_TITLE, QUICK_PICKS_SUBTITLE, picks))
        }
    }

    private fun assemble(state: Parts): HomeFeed {
        val favArtists = state.top.map { FavArtist(
                it.name,
                it.count,
                state.hits[it.name],
                podcast = it.name in state.podcasts,
                cover = state.podcasts[it.name],
            ) }
        return HomeFeed(
            favPlaylists = state.favPlaylists,
            favArtists = favArtists,
            sections = listOfNotNull(state.quick) + state.sections + state.genreSections,
            replay = state.replay,
            taste = state.taste,
            forgotten = state.forgotten,
            ready = !state.loading,
            quickLoading = state.quickLoading,
            surprise = surprisePoolOf(state.surpriseHistory, state.quick?.tracks.orEmpty(), state.blockedKeys),
        )
    }
}
