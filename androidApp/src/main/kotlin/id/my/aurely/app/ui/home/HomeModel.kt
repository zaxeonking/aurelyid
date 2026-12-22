package id.my.aurely.app.ui.home

import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.player.DislikedTracks
import id.my.aurely.shared.domain.player.SimilarTrackSource
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.home.HomeFeedRunner
import id.my.aurely.shared.home.HomeFeedService
import id.my.aurely.shared.home.HomeInputs
import id.my.aurely.shared.home.HomeShelfStore
import id.my.aurely.shared.home.ListenSignalStore
import id.my.aurely.shared.home.ListenSignals
import id.my.aurely.shared.home.PlayTimeLog
import id.my.aurely.shared.home.QuickPicksCache
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.LinkKind
import id.my.aurely.shared.home.LinkMeta
import id.my.aurely.shared.home.LinkMetaSource
import id.my.aurely.shared.home.LocalLinkData
import id.my.aurely.shared.home.PinnedLink
import id.my.aurely.shared.home.SpeedDialLinkRefresher
import id.my.aurely.shared.home.SpeedDialLinks
import id.my.aurely.shared.home.SpeedDialPins
import id.my.aurely.shared.home.pickSurpriseSeed
import id.my.aurely.shared.search.SearchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val HOME_FRESH_MS = 10 * 60_000L

private const val HOME_BACKGROUND_REFRESH_MS = 2 * 60_000L

class HomeModel(
    private val scope: CoroutineScope,
    val service: HomeFeedService,
    private val clock: Clock,
    logger: Logger,
    private val library: LibraryRepository,
    private val mine: UserPlaylistRepository,
    private val playLog: PlayLogRepository,
    private val searchHistory: SearchHistoryStore,
    private val listenSignals: ListenSignalStore? = null,
    similar: SimilarTrackSource? = null,
    private val dislikes: DislikedTracks? = null,
    private val playTimes: PlayTimeLog? = null,
    val speedDial: SpeedDialPins? = null,
    val speedDialLinks: SpeedDialLinks? = null,
    quickCache: QuickPicksCache? = null,
    recCache: id.my.aurely.shared.home.RecSectionsCache? = null,
    genreCache: id.my.aurely.shared.home.RecSectionsCache? = null,
    linkMetaSource: LinkMetaSource? = null,
) {
    private val linkRefresher = speedDialLinks?.let { SpeedDialLinkRefresher(it, linkMetaSource) }
    private var remoteLinkRefreshRunning = false

    private val feedThread = Dispatchers.Default.limitedParallelism(1)
    private val feedScope = CoroutineScope(scope.coroutineContext + feedThread)

    val runner = HomeFeedRunner(feedScope, service, clock, logger, similar = similar, quickCache = quickCache, sectionRadio = similar, recCache = recCache, genreCache = genreCache)
    val shelves = HomeShelfStore(scope, service, logger)

    var shown: id.my.aurely.shared.home.HomeFeed? = null

    val recent: Flow<List<RecentPlay>> get() = library.recent()

    fun stop() {
        feedScope.launch { runner.stop() }
    }

    suspend fun start() {
        speedDial?.restore()
        speedDialLinks?.restore()
        ensureTicker()
        if (runner.isFresh(HOME_FRESH_MS)) {
            refreshRemoteLinks(mine.playlists().first(), library.savedPlaylists().first())
        } else {
            val inputs = readInputs()
            withContext(feedThread) { runner.start(inputs) }
            refreshRemoteLinks(inputs.mine, inputs.saved)
        }
        combine(library.recent(), library.savedPlaylists(), mine.playlistsShared) { r, s, m -> Triple(r, s, m) }
            .conflate()
            .collect { (r, s, m) ->
                val links = withContext(feedThread) {
                    runner.updateLibrary(r, s, m)
                    localLinkData(m, s)
                }
                linkRefresher?.refreshLocal(links)
            }
    }

    private suspend fun readInputs() =
        withContext(Dispatchers.Default) { HomeInputs(
            recent = library.recent().first(),
            saved = library.savedPlaylists().first(),
            mine = mine.playlists().first(),
            playLog = playLog.entries().first(),
            searchHistory = searchHistory.read(),
            signals = listenSignals?.read() ?: ListenSignals.EMPTY,
            blockedKeys = dislikes?.keySet().orEmpty(),
            playTimes = playTimes?.read().orEmpty(),
            episodeIdentities = runCatching { mine.episodeIdentities() }.getOrDefault(emptySet()),
        ) }

    private var ticker: Job? = null

    private fun ensureTicker() {
        if (ticker?.isActive == true) return
        ticker =
            scope.launch {
                while (true) {
                    delay(HOME_BACKGROUND_REFRESH_MS)
                    try {
                        if (runner.current.ready) {
                            val inputs = readInputs()
                            withContext(feedThread) { runner.refreshQuiet(inputs) }
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                    }
                }
            }
    }

    private fun refreshRemoteLinks(
        m: List<UserPlaylist>,
        s: List<SavedPlaylist>,
    ) {
        val refresher = linkRefresher ?: return
        if (remoteLinkRefreshRunning) return
        remoteLinkRefreshRunning = true
        scope.launch {
            try {
                refresher.refreshLocal(localLinkData(m, s))
                refresher.refreshRemote(clock.nowMs())
            } finally {
                remoteLinkRefreshRunning = false
            }
        }
    }

    private fun localLinkData(
        m: List<UserPlaylist>,
        s: List<SavedPlaylist>,
    ) = LocalLinkData(
        mine = m.filter { it.id != LIKED_ID }.associate { it.id to LinkMeta(title = it.name, coverUrl = id.my.aurely.app.ui.image.firstCoverOf(it.tracks)) },
        saved = s.associate { it.playlist.id to LinkMeta(title = it.playlist.title, subtitle = it.playlist.author, coverUrl = it.playlist.coverUrl) },
    )

    suspend fun surpriseMix(): id.my.aurely.shared.home.SurpriseMix? {
        val played = withContext(Dispatchers.Default) { playLog.entries().first().map { it.track } }
        return id.my.aurely.shared.home.buildSurpriseMix(
            random = kotlin.random.Random.Default,
            genres = service.browseGenres().orEmpty(),
            moodTracks = { service.moodTracks(it) },
            genreTracks = { service.genreTracks(it) },
            played = played,
            blockedKeys = dislikes?.keySet().orEmpty(),
        )
    }

    suspend fun savedPlaylist(id: String) = library.savedPlaylists().first().firstOrNull { it.playlist.id == id }?.playlist

    suspend fun surpriseSeed(link: PinnedLink): Track? {
        val tracks: List<Track>? =
            when (link.kind) {
                LinkKind.Mine -> mine.playlists().first().firstOrNull { it.id == link.id }?.tracks
                LinkKind.Saved -> library.savedPlaylists().first().firstOrNull { it.playlist.id == link.id }?.playlist?.tracks
                LinkKind.Playlist -> service.playlistDetail(link.id)?.tracks
                LinkKind.Artist, LinkKind.Album -> null
            }
        return tracks?.let { pickSurpriseSeed(it) }
    }
}
