package id.my.aurely.app.ui.search

import id.my.aurely.shared.library.sourceSaveNotice
import id.my.aurely.shared.library.saveSourcePlaylist
import id.my.aurely.shared.library.noticeForError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.catalog.Genre
import id.my.aurely.shared.home.ArtistOpen
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.HomeFeedService
import id.my.aurely.shared.home.Mood
import id.my.aurely.shared.search.ArtistSearchRunner
import id.my.aurely.shared.search.PodcastSearchRunner
import id.my.aurely.shared.search.BrowseDetailLoader
import id.my.aurely.shared.search.BrowseHints
import id.my.aurely.shared.search.SearchHistoryStore
import id.my.aurely.shared.search.SearchRunner
import id.my.aurely.shared.search.classifyImportInput
import id.my.aurely.shared.search.ImportInput
import id.my.aurely.shared.search.SearchMode
import id.my.aurely.shared.search.SubmitPlan
import id.my.aurely.shared.search.planSubmit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SearchModel(
    private val scope: CoroutineScope,
    val search: SearchRunner,
    val artists: ArtistSearchRunner,
    val podcasts: PodcastSearchRunner,
    val follows: FollowedArtistsModel,
    val detail: BrowseDetailLoader,
    val hints: BrowseHints,
    private val service: HomeFeedService,
    private val library: LibraryRepository,
    private val history: SearchHistoryStore,
    private val podcastHistory: SearchHistoryStore,
    private val mine: UserPlaylistRepository,
    playLog: PlayLogRepository,
    val nameOrder: Comparator<String>,
    private val suggestions: id.my.aurely.shared.data.remote.SearchSuggestionsApi,
    private val prefs: id.my.aurely.shared.library.PlaylistPrefsStore,
    private val queue: () -> id.my.aurely.shared.domain.player.QueueSnapshot,
    private val dispatch: (id.my.aurely.shared.domain.player.PlayerEvent) -> Unit,
    private val enqueue: suspend (Track) -> id.my.aurely.shared.domain.download.EnqueueResult,
    private val lyricIndex: id.my.aurely.shared.domain.lyrics.LyricSearchIndex? = null,
    private val catalogSearch: suspend (String, id.my.aurely.shared.search.CatalogKind) -> List<id.my.aurely.shared.search.CatalogItem> = { _, _ -> emptyList() },
    private val markAlbum: suspend (String) -> Unit = {},
) {
    private val catalogCache = HashMap<Pair<String, id.my.aurely.shared.search.CatalogKind>, List<id.my.aurely.shared.search.CatalogItem>>()

    suspend fun catalog(query: String, kind: id.my.aurely.shared.search.CatalogKind): List<id.my.aurely.shared.search.CatalogItem> =
        catalogCache[query to kind] ?: catalogSearch(query, kind).also { if (it.isNotEmpty()) catalogCache[query to kind] = it }

    suspend fun searchLyrics(query: String): List<id.my.aurely.shared.domain.lyrics.LyricHit> = lyricIndex?.search(query, limit = 8).orEmpty()

    private var started = false

    fun start() {
        if (started) return
        started = true
        search.restoreLast()
        artists.loadRecent()
        podcasts.loadRecent()
        follows.start()
    }

    val saved: Flow<List<SavedPlaylist>> get() = library.savedPlaylists()
    val recent: Flow<List<RecentPlay>> get() = library.recent()
    val minePlaylists: Flow<List<UserPlaylist>> = mine.playlistsShared

    val mineSummaries: Flow<List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>> = mine.playlistSummaries
    val likedKeys: Flow<Set<String>> = mine.likedIdentities
    val playLogEntries: Flow<List<PlayLogEntry>> = playLog.entries()

    suspend fun genres(): List<Genre>? = service.browseGenres()

    suspend fun surpriseMix(): id.my.aurely.shared.home.SurpriseMix? =
        id.my.aurely.shared.home.buildSurpriseMix(
            random = kotlin.random.Random.Default,
            genres = service.browseGenres().orEmpty(),
            moodTracks = { service.moodTracks(it) },
            genreTracks = { service.genreTracks(it) },
            played = playLogEntries.first().map { it.track },
        )

    suspend fun moodTracks(mood: Mood): List<Track>? = service.moodTracks(mood.query)

    suspend fun suggestFast(text: String): List<String> = suggestions.suggestPrimary(text, limit = 6)

    suspend fun suggest(text: String): List<String> = suggestions.suggest(text, limit = 6)

    suspend fun addAsPlaylist(playlist: id.my.aurely.shared.domain.playlist.RemotePlaylist) =
        when (val r = id.my.aurely.shared.library.saveSourcePlaylist(mine, playlist.id, playlist.title, playlist.tracks)) {
            is id.my.aurely.shared.core.result.Outcome.Ok -> id.my.aurely.shared.library.sourceSaveNotice(r.value)
            is id.my.aurely.shared.core.result.Outcome.Err -> id.my.aurely.shared.library.noticeForError(r.error)
        }

    suspend fun addDetailAsPlaylist(
        id: String,
        title: String,
        tracks: List<Track>,
        asAlbum: Boolean = false,
    ) = when (val r = saveSourcePlaylist(mine, "detail:$id", title, tracks)) {
        is Outcome.Ok -> {
            if (asAlbum && !r.value.existed) markAlbum(r.value.playlist.id)
            sourceSaveNotice(r.value, album = asAlbum)
        }
        is Outcome.Err -> noticeForError(r.error)
    }

    suspend fun removeSourcePlaylist(
        sourceId: String,
        summaries: List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>,
    ): id.my.aurely.shared.library.LibraryNotice? {
        val target = summaries.firstOrNull { it.sourceId == sourceId } ?: return null
        return when (val r = mine.delete(listOf(target.id))) {
            is id.my.aurely.shared.core.result.Outcome.Ok -> id.my.aurely.shared.library.deletedNotice(r.value.map { it.name }.ifEmpty { listOf(target.name) })
            is id.my.aurely.shared.core.result.Outcome.Err -> id.my.aurely.shared.library.noticeForError(r.error)
        }
    }

    fun addToQueue(
        track: Track,
        position: id.my.aurely.shared.domain.player.QueuePosition = id.my.aurely.shared.domain.player.QueuePosition.End,
    ): id.my.aurely.shared.library.LibraryNotice {
        if (id.my.aurely.shared.library.isCurrentTrack(queue(), track)) {
            return id.my.aurely.shared.library.LibraryNotice.QueueResult(id.my.aurely.shared.domain.player.QueueAddResult.Current)
        }
        val result = id.my.aurely.shared.library.previewQueueAdd(queue(), track, position, fromSearch = true)
        dispatch(id.my.aurely.shared.domain.player.UserAction.AddToQueue(track, position, fromSearch = true))
        return id.my.aurely.shared.library.LibraryNotice.QueueResult(result)
    }

    fun isCurrent(track: Track): Boolean = id.my.aurely.shared.library.isCurrentTrack(queue(), track)

    fun downloadTrack(
        track: Track,
        onNotice: (id.my.aurely.shared.library.LibraryNotice) -> Unit,
    ) {
        scope.launch { onNotice(id.my.aurely.shared.library.LibraryNotice.TrackDownload(enqueue(track))) }
    }

    fun menuContext(): id.my.aurely.shared.library.MenuQueueContext {
        val snapshot = queue()
        return id.my.aurely.shared.library.MenuQueueContext(snapshot, snapshot.index?.let { snapshot.queue.getOrNull(it) })
    }

    suspend fun removeFromPlaylist(
        track: Track,
    ): id.my.aurely.shared.library.LibraryNotice? {
        val target = id.my.aurely.shared.library.removalTarget(mine.playlists().first(), track) ?: return null
        return when (val r = mine.removeTracks(target.playlistId, listOf(target.entryId))) {
            is id.my.aurely.shared.core.result.Outcome.Ok -> id.my.aurely.shared.library.tracksRemovedNotice(1)
            is id.my.aurely.shared.core.result.Outcome.Err -> id.my.aurely.shared.library.noticeForError(r.error)
        }
    }

    suspend fun toggleLike(track: Track): id.my.aurely.shared.library.LibraryNotice {
        val podcast = mine.isPodcastLike(track)
        return when (val r = mine.toggleLike(track)) {
            is id.my.aurely.shared.core.result.Outcome.Ok -> id.my.aurely.shared.library.LibraryNotice.LikeChanged(r.value, podcast)
            is id.my.aurely.shared.core.result.Outcome.Err -> id.my.aurely.shared.library.noticeForError(r.error)
        }
    }

    fun reload(url: String) {
        search.submit(url)
    }

    suspend fun readHistory(): List<String> = history.read()

    suspend fun clearHistory() {
        history.clear()
    }

    private fun remember(query: String) {
        scope.launch { history.record(query) }
    }

    suspend fun readPodcastHistory(): List<String> = podcastHistory.read()

    suspend fun clearPodcastHistory() {
        podcastHistory.clear()
    }

    private fun rememberPodcast(query: String) {
        scope.launch { podcastHistory.record(query) }
    }

    fun submit(
        text: String,
        mode: SearchMode,
    ): SubmitPlan {
        val plan = planSubmit(text, mode)
        when (plan) {
            is SubmitPlan.Empty -> Unit
            is SubmitPlan.SearchArtist -> {
                artists.search(plan.query)
            }
            is SubmitPlan.SearchPodcast -> {
                rememberPodcast(plan.query)
                podcasts.search(plan.query)
            }
            is SubmitPlan.Load -> {
                (classifyImportInput(text) as? ImportInput.Search)?.let { remember(it.query) }
                if (plan.switchToTrack) artists.setMode(SearchMode.Track)
                search.submit(text)
            }
        }
        return plan
    }

    fun liveSearch(query: String) {
        search.submit(query)
    }

    fun pickRecent(
        text: String,
        mode: SearchMode,
    ) {
        if (mode == SearchMode.Podcast) {
            rememberPodcast(text)
            podcasts.search(text)
        } else if (mode == SearchMode.Artist) {
            artists.search(text)
        } else {
            remember(text)
            search.submit(text)
        }
    }

    private var fromFeed = false
    private var focusPending = false

    fun requestFocus() {
        focusPending = true
    }

    fun consumeFocusRequest(): Boolean = (focusPending && !fromFeed).also { focusPending = false }

    fun consumeFeedReturn(): Boolean = fromFeed.also { fromFeed = false }

    fun openArtist(artist: Artist) {
        fromFeed = true
        artists.setMode(SearchMode.Artist)
        artists.open(artist, fromRecent = true)
    }

    fun openFollowed(artist: Artist) {
        open(if (id.my.aurely.shared.search.isRemoteArtistId(artist.id)) ArtistOpen.ByName(artist.name) else ArtistOpen.Profile(artist))
    }

    fun open(target: ArtistOpen) {
        when (target) {
            is ArtistOpen.Profile -> openArtist(target.artist)
            is ArtistOpen.Podcast -> {
                artists.setMode(SearchMode.Podcast)
                podcasts.openByName(target.name)
            }
            is ArtistOpen.ByName -> {
                fromFeed = true
                artists.setMode(SearchMode.Artist)
                artists.search(target.name)
            }
        }
    }

    suspend fun artistMatches(text: String): List<Artist> = artists.cachedSearch(text).take(3)

    fun loadSaved(url: String) {
        artists.setMode(SearchMode.Track)
        search.submit(url)
    }

    fun openSaved(playlist: id.my.aurely.shared.domain.playlist.RemotePlaylist) {
        artists.setMode(SearchMode.Track)
        search.restore(playlist)
    }

    fun reset() {
        search.clear()
        artists.clear()
        podcasts.clear()
    }

    fun playVideo(
        track: Track,
        videoId: String,
        play: (List<Track>, Int) -> Unit,
    ) {
        scope.launch {
            podcasts.pinVideo(track, videoId)
            play(listOf(track), 0)
        }
    }

    fun playEpisodes(
        tracks: List<Track>,
        index: Int,
        play: (List<Track>, Int) -> Unit,
    ) {
        scope.launch {
            podcasts.pinEpisodes(tracks.drop(index).take(EPISODE_PIN_AHEAD))
            play(tracks, index)
        }
    }
}

private const val EPISODE_PIN_AHEAD = 8
