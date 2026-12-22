@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package id.my.aurely.app.ui.search

import id.my.aurely.app.designsystem.collectAsStateCached
import id.my.aurely.app.designsystem.smoothScrollToTop
import id.my.aurely.app.designsystem.MvTopNotice
import id.my.aurely.app.designsystem.MvToastPill
import androidx.compose.foundation.background
import id.my.aurely.app.designsystem.MvPresence
import id.my.aurely.app.designsystem.mvItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.MvChip
import id.my.aurely.app.designsystem.MvSectionHeader
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.shared.domain.catalog.Genre
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.activeRowKey
import id.my.aurely.shared.home.moodById
import id.my.aurely.shared.home.rowActivityOf
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.NavFeatures
import id.my.aurely.shared.navigation.SearchView
import id.my.aurely.shared.search.LIVE_SEARCH_DEBOUNCE_MS
import id.my.aurely.shared.search.BROWSE_DEFAULT_TITLE
import id.my.aurely.shared.search.BrowseDetailState
import id.my.aurely.shared.search.ImportInput
import id.my.aurely.shared.search.SearchBody
import id.my.aurely.shared.search.classifyImportInput
import id.my.aurely.shared.search.SearchMode
import id.my.aurely.shared.search.SearchStatus
import id.my.aurely.shared.search.SubmitPlan
import id.my.aurely.shared.search.collectAllSongs
import id.my.aurely.shared.search.liveSearchQuery
import id.my.aurely.shared.search.pickSurpriseMood
import id.my.aurely.shared.search.searchBody
import id.my.aurely.shared.search.surpriseToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

class SearchActions(
    val navigate: (AppRoute) -> Unit,
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    val startRadio: (Track) -> Unit = {},
    val shareSong: ((Track) -> Unit)? = null,
    val openPlayer: () -> Unit = {},
    val playTrackAt: (Track, Double) -> Unit = { track, _ -> playTracks(listOf(track), 0) },
)

private const val TOAST_MS = 2_600L

@Composable
fun SearchScreen(
    model: SearchModel,
    route: AppRoute.Search,
    features: NavFeatures,
    playbackStatus: PlaybackStatus,
    currentTrack: Track?,
    contentPadding: PaddingValues,
    actions: SearchActions,
    tools: id.my.aurely.app.ui.library.PlaylistToolsModel,
    picker: id.my.aurely.app.ui.library.PlaylistPickerModel,
    isOnline: () -> Boolean,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<String?>(null) }
    var saveNotice by remember { mutableStateOf<id.my.aurely.shared.library.LibraryNotice?>(null) }
    val saveNoticeText = saveNotice?.let { id.my.aurely.app.ui.library.libraryNoticeText(it) }
    LaunchedEffect(saveNotice, saveNoticeText) {
        if (saveNoticeText != null) {
            toast = saveNoticeText
            saveNotice = null
        }
    }

    LaunchedEffect(Unit) { model.start() }

    val searchState by model.search.state.collectAsState()
    val availability by tools.availability.collectAsState()
    val checkingNow by tools.checking.collectAsState()
    val postToolNotice = remember { { notice: id.my.aurely.shared.library.LibraryNotice -> saveNotice = notice } }
    val toolSheets = id.my.aurely.app.ui.library.rememberPlaylistToolSheets(tools, postToolNotice)
    val checkTarget =
        searchState.result?.takeIf {
            searchState.status == SearchStatus.Success && it.kind == id.my.aurely.shared.domain.playlist.PlaylistKind.Remote && it.tracks.isNotEmpty()
        }
    LaunchedEffect(checkTarget?.id, checkTarget?.tracks?.size) {
        if (checkTarget == null) {
            tools.clearAvailability()
        } else if (isOnline()) {
            tools.ensureAvailabilityCheck("${checkTarget.id}:${checkTarget.tracks.size}", checkTarget.tracks)
        }
    }
    val checkPending = checkTarget != null && isOnline() && availability.isEmpty()
    val lockPlayback = checkTarget != null && (checkingNow || checkPending)
    val availabilityPanel: (@Composable () -> Unit)? =
        checkTarget?.let { target ->
            {
                val offline = !isOnline()
                if (offline || availability.isNotEmpty()) {
                    id.my.aurely.app.ui.library.AvailabilityPanel(
                        summary = id.my.aurely.shared.library.summarizeAvailability(target.tracks, availability),
                        offline = offline,
                        missing = id.my.aurely.shared.library.unavailableTracks(target.tracks, availability),
                        onRerun = { tools.checkAvailability(target.tracks) },
                        onManual = toolSheets::manualSearch,
                        modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp),
                    )
                }
            }
        }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MS)
            toast = null
        }
    }

    val artistState by model.artists.state.collectAsState()
    val podcastState by model.podcasts.state.collectAsState()
    var podcastPage by rememberSaveable(podcastState.selected?.id) { mutableStateOf(0) }
    var podcastFilter by rememberSaveable(podcastState.selected?.id) { mutableStateOf("") }
    var artistSongFilter by rememberSaveable(artistState.selected?.id) { mutableStateOf("") }
    val followedArtists by model.follows.list.collectAsState()
    val followContext = androidx.compose.ui.platform.LocalContext.current
    val saved by model.saved.collectAsStateCached("search.saved", emptyList())
    val recent by model.recent.collectAsStateCached("search.recent", emptyList())
    val minePlaylists by model.mineSummaries.collectAsStateCached("search.mine", emptyList())
    val likedKeys by model.likedKeys.collectAsStateCached("search.liked", emptySet())
    val trackPlaylistIndex = id.my.aurely.app.ui.LocalTrackPlaylists.current

    var text by id.my.aurely.app.session.rememberPersistedText("search.text") {
        when (artistState.mode) {
            SearchMode.Artist -> artistState.submitted
            SearchMode.Podcast -> podcastState.submitted
            SearchMode.Track -> searchState.input
        }
    }
    var validation by remember { mutableStateOf<String?>(null) }
    var typedText by remember { mutableStateOf<String?>(null) }
    var lyricHits by remember { mutableStateOf<List<id.my.aurely.shared.domain.lyrics.LyricHit>>(emptyList()) }
    LaunchedEffect(text, artistState.mode) {
        if (artistState.mode != SearchMode.Track) {
            lyricHits = emptyList()
        } else {
            kotlinx.coroutines.delay(400)
            lyricHits = model.searchLyrics(text)
        }
    }
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    var podcastHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var filter by rememberSaveable { mutableStateOf("") }
    var genres by remember { mutableStateOf<List<Genre>>(emptyList()) }
    var surprising by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var liveSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    var matches by remember { mutableStateOf<List<id.my.aurely.shared.domain.catalog.Artist>>(emptyList()) }
    var resultFilter by rememberSaveable(searchState.requestId) { mutableStateOf("") }

    val mode = artistState.mode
    val searchBusy =
        when (mode) {
            SearchMode.Track -> searchState.status == SearchStatus.Loading
            SearchMode.Artist -> artistState.phase == id.my.aurely.shared.search.ArtistPhase.Searching
            SearchMode.Podcast -> podcastState.phase == id.my.aurely.shared.search.PodcastPhase.Searching
        }
    var albumFromResults by rememberSaveable { mutableStateOf<String?>(null) }
    val routeAlbumId = route.id
    val body =
        if (mode == SearchMode.Track && albumFromResults != null && route.view == SearchView.Album && routeAlbumId == albumFromResults) {
            SearchBody.Detail(SearchView.Album, routeAlbumId.orEmpty())
        } else {
            searchBody(mode, searchState.opened, route)
        }
    LaunchedEffect(routeAlbumId, route.view) {
        if (albumFromResults != null && (route.view != SearchView.Album || routeAlbumId != albumFromResults)) albumFromResults = null
    }
    val allSongs =
        if (body == SearchBody.AllSongs) {
            remember(searchState.result, saved, recent) {
                collectAllSongs(
                    listOf(searchState.result?.tracks.orEmpty()) + saved.map { it.playlist.tracks } + listOf(recent.map { it.track }),
                )
            }
        } else {
            emptyList()
        }

    val detail = body as? SearchBody.Detail
    var detailQuery by remember(detail) { mutableStateOf("") }
    val detailState by produceState<BrowseDetailState>(BrowseDetailState.Loading, detail) {
        value = BrowseDetailState.Loading
        if (detail != null) value = model.detail.load(detail.view, detail.id)
    }
    val detailTitle =
        remember(detail) {
            when {
                detail == null -> BROWSE_DEFAULT_TITLE
                detail.view == SearchView.Mood -> moodById(detail.id)?.title ?: BROWSE_DEFAULT_TITLE
                else -> model.hints.get(detail.view, detail.id)?.name ?: BROWSE_DEFAULT_TITLE
            }
        }

    LaunchedEffect(Unit) { history = model.readHistory() }
    LaunchedEffect(podcastState.submitted) {
        delay(150)
        podcastHistory = model.readPodcastHistory()
    }
    LaunchedEffect(Unit) {
        if (model.consumeFocusRequest()) {
            delay(80)
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(mode, artistState.phase) {
        if (mode == SearchMode.Artist && artistState.phase == id.my.aurely.shared.search.ArtistPhase.Idle && model.consumeFeedReturn()) {
            model.artists.setMode(SearchMode.Track)
        }
    }
    LaunchedEffect(filter, body is SearchBody.AllSongs) {
        val q = filter.trim()
        if (body !is SearchBody.AllSongs || q.length < 2) {
            matches = emptyList()
            return@LaunchedEffect
        }
        delay(400)
        matches = model.artistMatches(q)
    }
    LaunchedEffect(searchState.requestId, artistState.submitted) {
        delay(150)
        history = model.readHistory()
    }
    LaunchedEffect(body is SearchBody.Browse) {
        if (body is SearchBody.Browse && genres.isEmpty()) model.genres()?.let { genres = it }
    }
    LaunchedEffect(text, mode, focused) {
        liveSuggestions = emptyList()
        if (!focused || mode != SearchMode.Track || text.trim().length < 2 || classifyImportInput(text) !is ImportInput.Search) {
            return@LaunchedEffect
        }
        delay(LIVE_SEARCH_DEBOUNCE_MS)
        liveSuggestions = try {
            model.suggestFast(text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(text, mode) {
        val submitted =
            when (mode) {
                SearchMode.Artist -> model.artists.state.value.submitted
                SearchMode.Podcast -> model.podcasts.state.value.submitted
                SearchMode.Track -> if (text == typedText) searchState.input else return@LaunchedEffect
            }
        val query = liveSearchQuery(text, submitted) ?: return@LaunchedEffect
        delay(LIVE_SEARCH_DEBOUNCE_MS)
        when (mode) {
            SearchMode.Artist -> model.artists.search(query)
            SearchMode.Podcast -> model.podcasts.search(query)
            SearchMode.Track -> if (searchState.input != query) model.liveSearch(query)
        }
    }

    val emptyTrack = stringResource(R.string.search_empty_track)
    val emptyArtist = stringResource(R.string.search_empty_artist)
    val emptyPodcast = stringResource(R.string.search_empty_podcast)
    val surpriseFailed = stringResource(R.string.search_surprise_failed)

    val postRowNotice = remember { { notice: id.my.aurely.shared.library.LibraryNotice -> saveNotice = notice } }
    val sheets = id.my.aurely.app.ui.library.rememberPlaylistSheets(picker, postRowNotice)
    val openTrackMenu =
        id.my.aurely.app.ui.search.rememberSearchTrackMenu(model, sheets, actions.playTracks, actions.startRadio, postRowNotice, shareSong = actions.shareSong)
    val rowActions =
        remember(likedKeys, openTrackMenu, model) {
            SearchRowActions(
                hintFor = { t, dir ->
                    id.my.aurely.shared.library.swipeHintFor(
                        selecting = false,
                        direction = dir,
                        selected = false,
                        liked = id.my.aurely.shared.domain.playlist.trackIdentity(t) in likedKeys,
                        offlineBlocked = false,
                        isCurrent = model.isCurrent(t),
                    )
                },
                onSwipe = { t, dir ->
                    when (id.my.aurely.shared.library.swipeActionFor(false, dir, model.isCurrent(t))) {
                        id.my.aurely.shared.library.SwipeAction.None -> Unit
                        id.my.aurely.shared.library.SwipeAction.AddToQueue -> postRowNotice(model.addToQueue(t))
                        id.my.aurely.shared.library.SwipeAction.ToggleLike -> scope.launch { postRowNotice(model.toggleLike(t)) }
                        id.my.aurely.shared.library.SwipeAction.ToggleSelect -> Unit
                    }
                },
                onMenu = openTrackMenu,
            )
        }

    val catalogQuery = searchState.input.takeIf { searchState.kind == id.my.aurely.shared.search.SearchInputKind.Search }
    val catalog = rememberCatalog(model, catalogQuery)
    val openCatalog: (id.my.aurely.shared.search.CatalogKind, id.my.aurely.shared.search.CatalogItem) -> Unit = { kind, item ->
        when (kind) {
            id.my.aurely.shared.search.CatalogKind.Video ->
                model.playVideo(
                    track =
                        id.my.aurely.shared.domain.track.Track(
                            id = id.my.aurely.shared.domain.track.TrackId("ytv-${item.id}"),
                            title = item.title,
                            artistText = item.subtitle.substringBefore(" • "),
                            album = "",
                            durationSeconds = null,
                            coverUrl = item.cover,
                            externalUrl = "https://music.youtube.com/watch?v=${item.id}",
                            isrc = null,
                        ),
                    videoId = item.id,
                ) { tracks, index ->
                    actions.playTracks(tracks, index)
                    actions.openPlayer()
                }
            id.my.aurely.shared.search.CatalogKind.Album -> {
                model.hints.put(
                    SearchView.Album,
                    item.id,
                    id.my.aurely.shared.search.BrowseHints.Hint(
                        name = item.title,
                        artist = item.subtitle.split(" \u2022 ").let { parts -> parts.getOrNull(1) ?: parts.firstOrNull() },
                        coverUrl = item.cover,
                    ),
                )
                albumFromResults = item.id
                actions.navigate(AppRoute.Search(SearchView.Album, item.id))
            }
            id.my.aurely.shared.search.CatalogKind.Artist -> {
                text = item.title
                model.artists.setMode(SearchMode.Artist)
                model.artists.search(item.title)
            }
        }
    }
    var selecting by remember { mutableStateOf(false) }
    var pickedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectState =
        remember(selecting, pickedIds) {
            if (!selecting) {
                null
            } else {
                SearchSelect(
                    isSelected = { t -> id.my.aurely.shared.domain.playlist.trackIdentity(t) in pickedIds },
                    toggle = { t ->
                        val id = id.my.aurely.shared.domain.playlist.trackIdentity(t)
                        pickedIds = if (id in pickedIds) pickedIds - id else pickedIds + id
                    },
                )
            }
        }
    val env =
        remember(gutter, actions, playbackStatus, currentTrack, rowActions, selectState) {
            SearchEnv(
                gutter = gutter,
                currentKey = activeRowKey(currentTrack, playbackStatus == PlaybackStatus.Idle),
                activity = rowActivityOf(playbackStatus),
                navigate = actions.navigate,
                up = actions.up,
                playTracks = actions.playTracks,
                playTrackAt = actions.playTrackAt,
                showToast = { toast = it },
                rows = rowActions,
                select = selectState,
            )
        }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    fun submit() {
        focusManager.clearFocus()
        keyboardController?.hide()
        val shareCode = id.my.aurely.shared.share.parseShareLink(text)
        if (shareCode != null) {
            validation = null
            actions.navigate(AppRoute.ImportShare(shareCode))
            return
        }
        validation =
            when (val plan = model.submit(text, mode)) {
                is SubmitPlan.Empty ->
                    when (plan.mode) {
                        SearchMode.Artist -> emptyArtist
                        SearchMode.Podcast -> emptyPodcast
                        SearchMode.Track -> emptyTrack
                    }
                else -> null
            }
    }

    val surpriseToastFormat = stringResource(id.my.aurely.app.R.string.home_surprise_toast, "\u0000")
    val surprise =
        id.my.aurely.app.ui.home.rememberSurpriseLauncher(
            load = { model.surpriseMix() },
            onPlay = { mix ->
                env.playTracks(mix.tracks, 0)
                toast = surpriseToastFormat.replace("\u0000", mix.title)
            },
            onFailed = { toast = surpriseFailed },
            onBusyChange = { surprising = it },
        )

    val titles = rememberSearchBrowseTitles()

    val stuck by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val leaveList: () -> Unit = {
        validation = null
        model.artists.setMode(SearchMode.Track)
        if (searchState.opened) {
            text = catalogQuery.orEmpty()
            typedText = null
        } else {
            text = ""
            typedText = null
            model.reset()
        }
    }
    val backLabel = stringResource(R.string.search_back)
    val backSpec: Triple<String, String, () -> Unit>? =
        when (body) {
            SearchBody.ArtistResults ->
                if (artistState.selected == null) {
                    Triple("artist:list-back", backLabel, leaveList)
                } else if (artistState.album == null) {
                    Triple("artist:back", backLabel, model.artists::back)
                } else {
                    Triple("artist:back", stringResource(R.string.search_back_albums), model.artists::closeAlbum)
                }
            SearchBody.PodcastResults ->
                if (podcastState.selected == null) {
                    Triple("podcast:list-back", backLabel, leaveList)
                } else {
                    Triple("podcast:back", backLabel, model.podcasts::back)
                }
            SearchBody.AllSongs ->
                Triple("all:back", stringResource(R.string.search_back_browse)) { env.up() }
            is SearchBody.Detail -> {
                val fromHome = body.view == SearchView.Playlist || body.view == SearchView.Album
                Triple("detail:back", stringResource(if (fromHome) R.string.search_back else R.string.search_back_browse)) {
                    env.up()
                }
            }
            else -> null
        }
    val pageKey: String? =
        when (body) {
            SearchBody.ArtistResults -> artistState.selected?.let { "artist:${it.id}:${artistState.album?.id}" }
            is SearchBody.Detail ->
                if (body.view == SearchView.Album || body.view == SearchView.Playlist) "detail:${body.id}" else null
            SearchBody.PodcastResults -> podcastState.selected?.let { "podcast:${it.id}" }
            else -> null
        }
    androidx.activity.compose.BackHandler(enabled = body == SearchBody.TrackResults) {
        text = ""
        typedText = null
        model.reset()
    }
    androidx.activity.compose.BackHandler(enabled = backSpec != null) { backSpec?.third?.invoke() }
    androidx.activity.compose.BackHandler(enabled = selecting) {
        selecting = false
        pickedIds = emptySet()
    }
    LaunchedEffect(pageKey) {
        selecting = false
        pickedIds = emptySet()
    }
    val pageTracks: List<id.my.aurely.shared.domain.track.Track> =
        when (body) {
            is SearchBody.Detail -> (detailState as? id.my.aurely.shared.search.BrowseDetailState.Ready)?.tracks.orEmpty()
            SearchBody.ArtistResults -> if (artistState.album != null) artistState.albumSongs else emptyList()
            else -> emptyList()
        }
    val pageState = remember(pageKey) { androidx.compose.foundation.lazy.LazyListState() }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = if (pageKey != null) pageState else listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + if (pageKey != null) 52.dp else 0.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
        ) {
            if (pageKey == null) {
            item(key = "title") { Box(mvItem()) {
                BasicText(
                    stringResource(R.string.search_title),
                    style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink, fontSize = 24.sp, lineHeight = 32.sp),
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 16.dp).semantics { heading() },
                )
             }}
            stickyHeader(key = "input") {
              Column {
               Box {
                SearchInput(
                    value = text,
                    mode = mode,
                    loading = searchBusy,
                    validationError = null,
                    history = emptyList(),
                    onValueChange = { next ->
                        validation = null
                        if (next.trim().isEmpty()) {
                            text = ""
                            typedText = null
                            model.artists.setMode(SearchMode.Track)
                            model.reset()
                        } else {
                            text = next
                            typedText = next
                        }
                    },
                    onSubmit = ::submit,
                    onModeChange = { model.artists.setMode(it) },
                    onPickRecent = {},
                    onFocusChange = { focused = it },
                    focusRequester = focusRequester,
                    onClearHistory = {},
                    gutter = gutter,
                    part = SearchInputPart.Field,
                    stuck = stuck,
                    onFieldTap = { if (stuck) scope.launch { listState.smoothScrollToTop() } },
                )
               }
               val pinned = backSpec
               if (pinned != null) {
                   Box(Modifier.padding(start = gutter, top = 0.dp, bottom = 8.dp)) {
                       BackPill(text = pinned.second, onClick = pinned.third, pinned = true)
                   }
               }
              }
            }
            item(key = "input-rest") { Box(mvItem()) {
                SearchInput(
                    value = text,
                    mode = mode,
                    loading = searchBusy,
                    validationError = validation,
                    history =
                        when {
                            body == SearchBody.Browse && mode == id.my.aurely.shared.search.SearchMode.Track -> history
                            mode == id.my.aurely.shared.search.SearchMode.Podcast && podcastState.selected == null -> podcastHistory
                            else -> emptyList()
                        },
                    onValueChange = {},
                    onSubmit = ::submit,
                    onModeChange = { model.artists.setMode(it) },
                    filters =
                        run {
                            val query =
                                when (mode) {
                                    SearchMode.Track -> catalogQuery.takeIf { body == SearchBody.TrackResults }
                                    SearchMode.Artist -> artistState.submitted
                                    SearchMode.Podcast -> podcastState.submitted
                                }?.takeIf { it.isNotBlank() }
                            query?.let {
                                @Composable {
                                    val selected =
                                        when (mode) {
                                            SearchMode.Track -> catalog.filter
                                            SearchMode.Artist -> ResultFilter.Artist
                                            SearchMode.Podcast -> ResultFilter.Podcast
                                        }
                                    CatalogChips(selected) { filter ->
                                        if (filter == ResultFilter.Podcast) {
                                            model.artists.setMode(SearchMode.Podcast)
                                            model.podcasts.search(query)
                                        } else {
                                            catalog.filter = filter
                                            if (mode != SearchMode.Track) {
                                                model.artists.setMode(SearchMode.Track)
                                                if (catalogQuery != query) model.submit(query, SearchMode.Track)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    onPickRecent = { picked ->
                        text = picked
                        validation = null
                        model.pickRecent(picked, mode)
                    },
                    onFocusChange = {},
                    focusRequester = focusRequester,
                    onClearHistory = {
                        scope.launch {
                            if (mode == id.my.aurely.shared.search.SearchMode.Podcast) {
                                model.clearPodcastHistory()
                                podcastHistory = emptyList()
                            } else {
                                model.clearHistory()
                                history = emptyList()
                            }
                        }
                    },
                    modifier = Modifier.padding(bottom = 24.dp),
                    gutter = gutter,
                    part = SearchInputPart.Rest,
                )
             }}
            if (mode == SearchMode.Track && focused && liveSuggestions.isNotEmpty()) {
                item(key = "live-search-suggestions") {
                    Column(Modifier.padding(horizontal = gutter).padding(bottom = 16.dp)) {
                        MvSectionHeader("Saran pencarian")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(liveSuggestions, key = { it }) { suggestion ->
                                MvChip(
                                    suggestion,
                                    selected = false,
                                    onClick = {
                                        text = suggestion
                                        validation = null
                                        liveSuggestions = emptyList()
                                        model.submit(suggestion, SearchMode.Track)
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    },
                                )
                            }
                        }
                    }
                }
            }
            }
            when (body) {
                SearchBody.ArtistResults ->
                    artistPanelItems(
                        state = artistState,
                        runner = model.artists,
                        env = env,
                        followed = followedArtists,
                        songFilter = artistSongFilter,
                        onSongFilterChange = { artistSongFilter = it },
                        onAddAlbumToLibrary = { id, title, tracks ->
                            scope.launch { saveNotice = model.addDetailAsPlaylist(id, title, tracks, asAlbum = true) }
                        },
                        isAlbumAdded = { id -> minePlaylists.any { it.sourceId == "detail:$id" } },
                        onSelect = { selecting = true },
                        onToggleFollow = { artist ->
                            model.follows.toggle(artist) { following ->
                                toast =
                                    followContext.getString(
                                        if (following) R.string.artist_follow_toast else R.string.artist_unfollow_toast,
                                        artist.name,
                                    )
                            }
                        },
                    )
                SearchBody.PodcastResults ->
                    podcastPanelItems(
                        state = podcastState,
                        runner = model.podcasts,
                        env = env,
                        onPlayEpisodes = { tracks, index -> model.playEpisodes(tracks, index, env.playTracks) },
                        onBack = model.podcasts::back,
                        page = podcastPage,
                        filter = podcastFilter,
                        onFilterChange = {
                            podcastFilter = it
                            podcastPage = 0
                        },
                        onPageChange = { next ->
                            podcastPage = next
                            scope.launch { (if (pageKey != null) pageState else listState).smoothScrollToTop() }
                        },
                        onSaveToPodcasts = { episodes ->
                            val show = podcastState.selected
                            if (show != null) {
                                sheets.chooseSave(
                                    episodes,
                                    onSaveDirect = { picker.saveAsPodcast(show.title, episodes, { postRowNotice(it.notice) }, show) },
                                    podcast = true,
                                )
                            }
                        },
                    )
                SearchBody.TrackResults -> {
                    if (catalogQuery == null || catalog.filter == ResultFilter.All || catalog.filter == ResultFilter.Music) {
                        trackResultsItems(
                        state = searchState,
                        env = env,
                        onRetry = model.search::retry,
                        availability = availabilityPanel,
                        playAllLocked = lockPlayback,
                        onAddAsPlaylist = {
                            val playlist = searchState.result
                            if (playlist != null) scope.launch { saveNotice = model.addAsPlaylist(playlist) }
                        },
                        addedAsPlaylist = searchState.result?.id?.let { id -> minePlaylists.any { it.sourceId == id } } == true,
                        onRemoveAsPlaylist = {
                            val id = searchState.result?.id
                            if (id != null) scope.launch { model.removeSourcePlaylist(id, minePlaylists)?.let { saveNotice = it } }
                        },
                        onAddToQueue =
                            if (currentTrack != null && searchState.result?.tracks?.firstOrNull()?.id == currentTrack.id) {
                                null
                            } else {
                                {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track == null) {
                                false
                            } else {
                                val notice = model.addToQueue(track)
                                saveNotice = notice
                                (notice as? id.my.aurely.shared.library.LibraryNotice.QueueResult)?.result in
                                    setOf(
                                        id.my.aurely.shared.domain.player.QueueAddResult.Started,
                                        id.my.aurely.shared.domain.player.QueueAddResult.Added,
                                        id.my.aurely.shared.domain.player.QueueAddResult.Moved,
                                    )
                            }
                                }
                            },
                        onAddToPlaylist = {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track != null) sheets.addTo(listOf(track))
                        },
                        addedToPlaylist =
                            searchState.result?.tracks?.firstOrNull()?.let { t -> trackPlaylistIndex.namesOf(t).isNotEmpty() } == true,
                        onRemoveFromPlaylist = {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track != null) scope.launch { model.removeFromPlaylist(track)?.let { saveNotice = it } }
                        },
                        onReload = { searchState.result?.url?.let(model::reload) },
                        reloading =
                            searchState.status == SearchStatus.Loading &&
                                searchState.result != null &&
                                searchState.result?.url == searchState.input,
                        filter = resultFilter,
                        onFilterChange = { resultFilter = it },
                        locked = { t -> lockPlayback && id.my.aurely.shared.library.isTrackLocked(true, availability[t.id.value]) },
                    )
                    }
                    if (catalogQuery != null) catalogSections(catalog, gutter, openCatalog)
                }
                SearchBody.AllSongs -> {
                    allSongsItems(
                        allSongs, filter, { filter = it }, searchState.status == SearchStatus.Loading, env,
                        artistMatches = matches,
                        onOpenArtist = { artist ->
                            model.openArtist(artist)
                            actions.navigate(AppRoute.Search())
                        },
                    )
                }
                is SearchBody.Detail ->
                    browseDetailItems(
                        view = body.view,
                        title = detailTitle,
                        state = detailState,
                        env = env,
                        query = detailQuery,
                        onQueryChange = { detailQuery = it },
                        pinId = body.id,
                        onAddToLibrary =
                            (detailState as? id.my.aurely.shared.search.BrowseDetailState.Ready)?.let { ready ->
                                { scope.launch { saveNotice = model.addDetailAsPlaylist(body.id, ready.title, ready.tracks, asAlbum = body.view == SearchView.Album) } }
                            },
                        addedToLibrary = minePlaylists.any { it.sourceId == "detail:${body.id}" },
                        onSelect = { selecting = true },
                        onOpenArtist = { artist ->
                            model.openArtist(artist)
                            actions.navigate(AppRoute.Search())
                        },
                    )
                SearchBody.Browse ->
                    browseItems(titles, env, features, model.hints, genres, surprising, surprise)
            }
            lyricHitItems(lyricHits, env)
        }
        if (pageKey != null && backSpec != null) {
            Box(Modifier.padding(start = gutter, top = contentPadding.calculateTopPadding() + 8.dp)) {
                BackPill(text = backSpec.second, onClick = backSpec.third, pinned = true)
            }
        }
        if (selecting && pageKey != null) {
            val chosen = pageTracks.filter { id.my.aurely.shared.domain.playlist.trackIdentity(it) in pickedIds }
            val colors = id.my.aurely.app.designsystem.MvTheme.colors
            androidx.compose.foundation.layout.Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(colors.bg)
                    .padding(horizontal = gutter)
                    .padding(top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                id.my.aurely.app.ui.library.SelectionBarRow {
                    androidx.compose.foundation.text.BasicText(
                        stringResource(R.string.selbar_count, chosen.size),
                        style = id.my.aurely.app.designsystem.MvTheme.type.bodyMedium.copy(color = colors.ink),
                        modifier = Modifier.weight(1f),
                    )
                    id.my.aurely.app.ui.library.SelectionTextAction(
                        stringResource(R.string.selbar_all),
                        onClick = { pickedIds = pageTracks.map { id.my.aurely.shared.domain.playlist.trackIdentity(it) }.toSet() },
                    )
                    id.my.aurely.app.ui.library.SelectionTextAction(
                        stringResource(R.string.selbar_done),
                        onClick = {
                            selecting = false
                            pickedIds = emptySet()
                        },
                        color = colors.accent,
                    )
                }
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    id.my.aurely.app.designsystem.MvButton(
                        text = stringResource(R.string.search_add_playlist),
                        onClick = {
                            sheets.addTo(chosen) {
                                selecting = false
                                pickedIds = emptySet()
                            }
                        },
                        enabled = chosen.isNotEmpty(),
                        leadingIcon = SearchIcons.ListPlus,
                    )
                    id.my.aurely.app.designsystem.MvButton(
                        text = stringResource(R.string.search_add_queue),
                        onClick = {
                            chosen.filterNot { it.id == currentTrack?.id }.map { model.addToQueue(it) }.lastOrNull()?.let(postRowNotice)
                        },
                        enabled = chosen.any { it.id != currentTrack?.id },
                        variant = id.my.aurely.app.designsystem.MvButtonVariant.Secondary,
                    )
                }
            }
        }
        MvTopNotice(toast, onDismiss = { toast = null }) { message -> MvToastPill(message) }
    }
}
