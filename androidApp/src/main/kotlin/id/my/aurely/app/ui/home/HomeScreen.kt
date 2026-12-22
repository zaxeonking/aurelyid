@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package id.my.aurely.app.ui.home

import id.my.aurely.app.designsystem.collectAsStateCached
import id.my.aurely.shared.home.QUICK_PICKS_SECTION_ID
import id.my.aurely.app.designsystem.MvLoadingDotsBlock
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import id.my.aurely.app.designsystem.smoothScrollToTop
import id.my.aurely.app.designsystem.MvTopNotice
import id.my.aurely.app.designsystem.MvToastPill
import id.my.aurely.app.designsystem.mvIn
import id.my.aurely.app.designsystem.MvPresence
import id.my.aurely.app.designsystem.mvPlace
import id.my.aurely.app.designsystem.mvDriftX
import id.my.aurely.app.designsystem.mvFadeUp
import id.my.aurely.app.designsystem.mvScaleIn
import id.my.aurely.app.designsystem.mvItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.ui.image.firstCoverOf
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.ArtistOpen
import id.my.aurely.shared.home.FavPlaylistAction
import id.my.aurely.shared.home.HomeBlock
import id.my.aurely.shared.home.LinkKind
import id.my.aurely.shared.home.PinnedLink
import id.my.aurely.shared.home.SurpriseTarget
import id.my.aurely.shared.home.ShelfAction
import id.my.aurely.shared.home.ShelfState
import id.my.aurely.shared.home.action
import id.my.aurely.shared.home.activeRowKey
import id.my.aurely.shared.home.greetingForHour
import id.my.aurely.shared.home.homeBlocks
import id.my.aurely.shared.home.openTarget
import id.my.aurely.shared.home.recentlyPlayed
import id.my.aurely.shared.home.rowActivityOf
import id.my.aurely.shared.home.route
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.NavFeatures
import id.my.aurely.shared.navigation.SearchView
import id.my.aurely.shared.search.BrowseHints
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import id.my.aurely.shared.home.sameArtist

class HomeActions(
    val navigate: (AppRoute) -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    val openArtist: (ArtistOpen) -> Unit,
    val loadSavedPlaylist: (url: String) -> Unit,
    val rememberHint: (SearchView, String, BrowseHints.Hint) -> Unit = { _, _, _ -> },
    val startRadio: (Track) -> Unit = {},
    val openSaved: (id.my.aurely.shared.domain.playlist.RemotePlaylist) -> Unit = {},
)

private const val TOAST_MS = 2_600L

@Composable
fun HomeScreen(
    model: HomeModel,
    features: NavFeatures,
    playbackStatus: PlaybackStatus,
    currentTrack: Track?,
    contentPadding: PaddingValues,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
    onSleepTimer: (() -> Unit)? = null,
    sleepTimerActive: Boolean = false,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<String?>(null) }
    val surpriseFormat = stringResource(R.string.home_surprise_toast, "\u0000")
    val surpriseToast = { title: String -> surpriseFormat.replace("\u0000", title) }

    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        model.start()
    }
    DisposableEffect(Unit) { onDispose { model.stop() } }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MS)
            toast = null
        }
    }

    val liveFlow = remember(model) { model.runner.feed.flowOn(Dispatchers.Default).conflate() }
    val live by liveFlow.collectAsState(initial = remember(model) { model.runner.current })
    val recent by model.recent.collectAsStateCached("home.recent", emptyList())
    val shelfStates = model.shelves.states.collectAsState()
    if (live.ready) SideEffect { model.shown = live }
    val prior = model.shown
    val feed =
        when {
            live.ready || prior == null -> live
            else -> {
                val quick = live.sections.firstOrNull { it.id == QUICK_PICKS_SECTION_ID }
                if (quick == null) prior else prior.copy(sections = listOf(quick) + prior.sections.filter { it.id != QUICK_PICKS_SECTION_ID })
            }
        }
    val recentTracks = remember(recent) { recentlyPlayed(recent) }
    var mounted by remember { mutableStateOf(if (prior != null) Int.MAX_VALUE else 0) }
    LaunchedEffect(Unit) {
        while (mounted < STAGGERED_BLOCKS) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            mounted++
        }
        mounted = Int.MAX_VALUE
    }
    val pinsFlow = remember(model) { model.speedDial?.pins ?: MutableStateFlow(emptyList<Track>()) }
    val pins by pinsFlow.collectAsState()
    val linksFlow = remember(model) { model.speedDialLinks?.links ?: MutableStateFlow(emptyList<PinnedLink>()) }
    val links by linksFlow.collectAsState()
    val surpriseFlow = remember(model) { model.speedDial?.surprisePinned ?: MutableStateFlow(false) }
    val surprisePinned by surpriseFlow.collectAsState()
    val blocks =
        remember(feed, recentTracks.isNotEmpty(), pins, surprisePinned, links) {
            homeBlocks(
                feed,
                recentTracks.isNotEmpty(),
                speedDialPins = if (model.speedDial != null) pins else null,
                surprisePinned = surprisePinned,
                speedDialLinks = links,
            )
        }
    val hasSpeedDialContent = blocks.any { it is HomeBlock.SpeedDial }
    val dialLoading = model.speedDial != null && live.quickLoading && !hasSpeedDialContent
    val surprisePinnedMsg = stringResource(R.string.notice_speed_dial_surprise_pinned)
    val surpriseUnpinnedMsg = stringResource(R.string.notice_speed_dial_surprise_unpinned)
    val savedMissingMsg = stringResource(R.string.notice_speed_dial_saved_missing)
    val surpriseFailedMsg = stringResource(R.string.search_surprise_failed)
    val launchSurprise =
        rememberSurpriseLauncher(
            load = { model.surpriseMix() },
            onPlay = { mix ->
                actions.playTracks(mix.tracks, 0)
                toast = surpriseToast(mix.title)
            },
            onFailed = { toast = surpriseFailedMsg },
        )
    val openArtistNamed: (String) -> Unit = { name ->
        scope.launch {
            val hit =
                withTimeoutOrNull(4_000L) { runCatching { model.service.resolveArtistByName(name) }.getOrNull() }
                    ?.takeIf { sameArtist(it.name, name) }
            actions.openArtist(if (hit != null) ArtistOpen.Profile(hit) else ArtistOpen.ByName(name))
            actions.navigate(AppRoute.Search())
        }
    }
    val openLink: (PinnedLink) -> Unit = { link ->
        when (link.kind) {
            LinkKind.Mine -> actions.navigate(AppRoute.MyPlaylist(link.id))
            LinkKind.Saved ->
                scope.launch {
                    val saved = model.savedPlaylist(link.id)
                    if (saved != null) actions.openSaved(saved) else toast = savedMissingMsg
                }
            LinkKind.Artist -> openArtistNamed(link.id)
            LinkKind.Album, LinkKind.Playlist -> {
                val view = if (link.kind == LinkKind.Album) SearchView.Album else SearchView.Playlist
                actions.rememberHint(view, link.id, BrowseHints.Hint(name = link.title, artist = link.subtitle, coverUrl = link.coverUrl))
                actions.navigate(AppRoute.Search(view, link.id))
            }
        }
    }
    val currentKey = activeRowKey(currentTrack, playbackStatus == PlaybackStatus.Idle)
    val activity = rowActivityOf(playbackStatus)
    val greeting = remember { greetingForHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    val accountProfile = id.my.aurely.app.ui.image.rememberDisplayProfile()

    fun onShelfAction(action: ShelfAction) {
        when (action) {
            is ShelfAction.PlayTracks -> actions.playTracks(action.tracks, action.index)
            else -> {
                when (action) {
                    is ShelfAction.OpenPlaylist ->
                        actions.rememberHint(SearchView.Playlist, action.id, BrowseHints.Hint(name = action.title))
                    is ShelfAction.OpenAlbum ->
                        actions.rememberHint(SearchView.Album, action.id, BrowseHints.Hint(action.title, action.artist, action.coverUrl))
                    else -> Unit
                }
                action.route()?.let(actions.navigate)
            }
        }
    }

    val pageProbe = id.my.aurely.app.shell.LocalPageScrollProbe.current
    val nearTopPx = with(androidx.compose.ui.platform.LocalDensity.current) { id.my.aurely.shared.playerui.SCROLL_NEAR_TOP_DP.dp.toPx() }
    LaunchedEffect(listState, pageProbe, nearTopPx) {
        var wasNear = false
        androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= nearTopPx }
            .collect { near ->
                if (near && !wasNear) pageProbe?.reportNearTop()
                wasNear = near
            }
    }

    val glowCover =
        blocks.filterIsInstance<HomeBlock.SpeedDial>().firstOrNull()?.let { dial ->
            dial.links.firstNotNullOfOrNull { it.coverUrl } ?: firstCoverOf(dial.tracks)
        } ?: firstCoverOf(recentTracks)
    val nearTop by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }

    Box(modifier.fillMaxSize()) {
        HomeTopGlow(glowCover, visible = nearTop, extraHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).clipToBounds(),
            contentPadding = PaddingValues(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding() + 24.dp),
        ) {
            item(key = "header") { Box(mvItem()) {
                HomeHeader(
                    greeting = greeting,
                    features = features,
                    currentRoute = AppRoute.Home,
                    onNavigate = actions.navigate,
                    part = HomeHeaderPart.Top,
                    profile = accountProfile,
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 8.dp),
                )
             }}
            if (dialLoading && blocks.none { it is HomeBlock.SpeedDial }) item(key = "dial-loading") { SpeedDialSkeleton(gutter) }
            items(blocks.take(mounted), contentType = { it::class }, key = { it.key }) { block -> Box(mvPlace()) {
                val blockIndex = blocks.indexOf(block)
                val scrollFx =
                    when (block) {
                        is HomeBlock.FavPlaylists -> Modifier
                        is HomeBlock.FavArtists -> Modifier.mvScaleIn()
                        is HomeBlock.Shelf -> Modifier.mvDriftX(direction = if (blockIndex % 2 == 0) 1 else -1)
                        else -> Modifier.mvFadeUp()
                    }
                Box(scrollFx.mvIn(blockIndex)) {
                    when (block) {
                        HomeBlock.Moods ->
                            HomeMoodsBlock(gutter, actions.navigate, Modifier.padding(top = HomeBlockSpacing), feed.taste)
                        HomeBlock.Recently ->
                            HomeRecentlyBlock(
                                tracks = recentTracks,
                                gutter = gutter,
                                currentKey = currentKey,
                                activity = activity,
                                onPlay = { actions.playTracks(recentTracks, it) },
                                onHistory = { actions.navigate(AppRoute.History) },
                            )
                        is HomeBlock.FavPlaylists ->
                            HomeFavPlaylists(block.items, gutter, onOpen = { fav ->
                                when (val a = fav.action()) {
                                    is FavPlaylistAction.OpenMine -> a.route()?.let(actions.navigate)
                                    is FavPlaylistAction.LoadSaved -> {
                                        actions.loadSavedPlaylist(a.url)
                                        actions.navigate(AppRoute.Search())
                                    }
                                    FavPlaylistAction.None -> Unit
                                }
                            })
                        is HomeBlock.Shelf -> {
                            LaunchedEffect(block.def.id) { model.shelves.ensure(block.def) }
                            HomeShelfSection(
                                def = block.def,
                                state = shelfStates.value[block.def.id] ?: ShelfState.Idle,
                                gutter = gutter,
                                currentKey = currentKey,
                                activity = activity,
                                onAction = ::onShelfAction,
                            )
                        }
                        is HomeBlock.FavArtists ->
                            HomeArtistsBlock(block.artists, gutter, onOpen = { fav ->
                                if (fav.hit != null || fav.podcast) {
                                    actions.openArtist(fav.openTarget())
                                    actions.navigate(AppRoute.Search())
                                } else {
                                    openArtistNamed(fav.name)
                                }
                            })
                        is HomeBlock.Recommendation ->
                            HomeRecommendationBlock(
                                section = block.section,
                                compact = block.compact,
                                gutter = gutter,
                                currentKey = currentKey,
                                activity = activity,
                                onPlay = { actions.playTracks(block.section.tracks, it) },
                            )
                        is HomeBlock.SpeedDial ->
                            if (dialLoading) SpeedDialSkeleton(gutter) else HomeSpeedDialBlock(
                                block = block,
                                gutter = gutter,
                                onPlay = { actions.playTracks(block.tracks, it) },
                                onOpenLink = openLink,
                                onUnpinLink = { link -> scope.launch { model.speedDialLinks?.toggle(link) } },
                                onToggleSurprisePin = {
                                    val next = !block.surprisePinned
                                    scope.launch { model.speedDial?.setSurprisePinned(next) }
                                    toast = if (next) surprisePinnedMsg else surpriseUnpinnedMsg
                                },
                                onSurprise = launchSurprise,
                            )
                        is HomeBlock.Replay -> HomeReplayBlock(block.tracks, gutter, onPlay = { actions.playTracks(block.tracks, it) })
                        is HomeBlock.Forgotten -> HomeForgottenBlock(block.tracks, gutter, currentKey, activity, onPlay = { actions.playTracks(block.tracks, it) })
                    }
                }
 }}
        }
        MvTopNotice(toast, onDismiss = { toast = null }) { message -> MvToastPill(message) }
    }
}

private const val STAGGERED_BLOCKS = 6

@Composable
private fun SpeedDialSkeleton(gutter: androidx.compose.ui.unit.Dp) {
    MvLoadingDotsBlock(Modifier.padding(horizontal = gutter).padding(top = HomeBlockSpacing), height = 120.dp)
}
