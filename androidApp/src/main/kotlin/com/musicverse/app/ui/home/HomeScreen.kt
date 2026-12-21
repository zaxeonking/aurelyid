@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.collectAsStateCached
import com.musicverse.shared.home.QUICK_PICKS_SECTION_ID
import com.musicverse.app.designsystem.MvLoadingDotsBlock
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
import com.musicverse.app.designsystem.smoothScrollToTop
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.MvToastPill
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.MvPresence
import com.musicverse.app.designsystem.mvPlace
import com.musicverse.app.designsystem.mvDriftX
import com.musicverse.app.designsystem.mvFadeUp
import com.musicverse.app.designsystem.mvScaleIn
import com.musicverse.app.designsystem.mvItem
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
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.image.firstCoverOf
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.ArtistOpen
import com.musicverse.shared.home.FavPlaylistAction
import com.musicverse.shared.home.HomeBlock
import com.musicverse.shared.home.LinkKind
import com.musicverse.shared.home.PinnedLink
import com.musicverse.shared.home.SurpriseTarget
import com.musicverse.shared.home.ShelfAction
import com.musicverse.shared.home.ShelfState
import com.musicverse.shared.home.action
import com.musicverse.shared.home.activeRowKey
import com.musicverse.shared.home.greetingForHour
import com.musicverse.shared.home.homeBlocks
import com.musicverse.shared.home.openTarget
import com.musicverse.shared.home.recentlyPlayed
import com.musicverse.shared.home.rowActivityOf
import com.musicverse.shared.home.route
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.search.BrowseHints
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.musicverse.shared.home.sameArtist

/** Yang Beranda butuh dari luar; semuanya lambda supaya layar tidak mengenal `MusicVerseApp`/pemutar. */
class HomeActions(
    val navigate: (AppRoute) -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Buka halaman artis: tampilannya 21.5, pemanggil menyusul `navigate(AppRoute.Search())`. */
    val openArtist: (ArtistOpen) -> Unit,
    /** Muat playlist Koleksi lewat tautan di tab Cari (21.5). */
    val loadSavedPlaylist: (url: String) -> Unit,
    /** Petunjuk judul/artis/sampul untuk detail playlist/album yang akan dibuka (D21-13, 21.5b). */
    val rememberHint: (SearchView, String, BrowseHints.Hint) -> Unit = { _, _, _ -> },
    /** Mulai radio dari lagu ini (petak "Kejutan" Speed dial). */
    val startRadio: (Track) -> Unit = {},
    /** Buka playlist Koleksi dari data perangkat di tab Cari (tanpa jaringan, tanpa fokus kolom cari). */
    val openSaved: (com.musicverse.shared.domain.playlist.RemotePlaylist) -> Unit = {},
)

private const val TOAST_MS = 2_600L

/**
 * Layar Beranda (tata letak gaya Mochy, rupa MusicVerse): kepala, lalu blok dari `homeBlocks` dalam
 * `LazyColumn` (item malas: deretan kurasi baru dimuat saat masuk komposisi, D21-14). [contentPadding] dari shell:
 * gutter horizontal dipakai untuk blok, deretan menyamping menembus sampai tepi.
 *
 * Belum: animasi `Reveal`/`mv-in`, tarik-untuk-segarkan, menu lagu, dan hentikan-saat-hasil-cari (21.5).
 */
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
    /** Null = tombol sleep timer disembunyikan; [sleepTimerActive] menyalakan titik koral (23.1). */
    onSleepTimer: (() -> Unit)? = null,
    sleepTimerActive: Boolean = false,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<String?>(null) }
    val surpriseFormat = stringResource(R.string.home_surprise_toast, "\u0000")
    val surpriseToast = { title: String -> surpriseFormat.replace("\u0000", title) }

    // Beri halaman dua frame untuk tergambar dulu sebelum data mulai diolah.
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

    // Perakitan feed di thread latar; pembaruan beruntun digabung (hanya yang terbaru dipakai).
    val liveFlow = remember(model) { model.runner.feed.flowOn(Dispatchers.Default).conflate() }
    val live by liveFlow.collectAsState(initial = remember(model) { model.runner.current })
    val recent by model.recent.collectAsStateCached("home.recent", emptyList())
    // Dibaca lewat `.value` di tempat yang butuh, supaya satu deretan selesai tidak menyusun ulang seluruh Beranda.
    val shelfStates = model.shelves.states.collectAsState()
    // Tampil seadanya dulu (cara Mochy): bahan lokal dan cache langsung muncul, bagian jaringan menyusul satu per satu.
    if (live.ready) SideEffect { model.shown = live }
    val prior = model.shown
    val feed =
        when {
            live.ready || prior == null -> live
            // Memuat ulang: isi lama tetap; hanya Quick picks (bahan Speed dial) yang boleh berganti duluan.
            else -> {
                val quick = live.sections.firstOrNull { it.id == QUICK_PICKS_SECTION_ID }
                if (quick == null) prior else prior.copy(sections = listOf(quick) + prior.sections.filter { it.id != QUICK_PICKS_SECTION_ID })
            }
        }
    val recentTracks = remember(recent) { recentlyPlayed(recent) }
    // Pembukaan pertama: blok dipasang satu per satu (tiap dua frame), bukan semua dalam satu frame.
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
    // Stale-while-revalidate: jika Speed dial lama masih tersedia, pertahankan kartu tersebut
    // saat Quick picks dihitung ulang. Skeleton hanya untuk pemuatan pertama tanpa konten lama.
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
    // Ketuk artis yang belum punya profil: cari dulu yang namanya sama dan buka profilnya langsung; hanya bila
    // tidak ketemu / lambat (> 4 dtk) jatuh ke daftar hasil pencarian nama itu.
    val openArtistNamed: (String) -> Unit = { name ->
        scope.launch {
            val hit =
                withTimeoutOrNull(4_000L) { runCatching { model.service.resolveArtistByName(name) }.getOrNull() }
                    ?.takeIf { sameArtist(it.name, name) }
            actions.openArtist(if (hit != null) ArtistOpen.Profile(hit) else ArtistOpen.ByName(name))
            actions.navigate(AppRoute.Search())
        }
    }
    // Membuka tautan Speed dial: dipakai ketukan kartu dan Kejutan yang jatuh pada tautan tanpa bibit radio.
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
    val accountProfile = com.musicverse.app.ui.image.rememberDisplayProfile()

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

    // Lapor posisi gulir asli ke shell begitu masuk zona dekat-atas, supaya disc mini player tidak nyangkut saat Beranda sudah di atas.
    val pageProbe = com.musicverse.app.shell.LocalPageScrollProbe.current
    val nearTopPx = with(androidx.compose.ui.platform.LocalDensity.current) { com.musicverse.shared.playerui.SCROLL_NEAR_TOP_DP.dp.toPx() }
    LaunchedEffect(listState, pageProbe, nearTopPx) {
        var wasNear = false
        androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= nearTopPx }
            .collect { near ->
                if (near && !wasNear) pageProbe?.reportNearTop()
                wasNear = near
            }
    }

    // Cahaya puncak mengambil warna sampul pertama yang tampil (petak Speed dial, kalau kosong: terakhir diputar).
    val glowCover =
        blocks.filterIsInstance<HomeBlock.SpeedDial>().firstOrNull()?.let { dial ->
            dial.links.firstNotNullOfOrNull { it.coverUrl } ?: firstCoverOf(dial.tracks)
        } ?: firstCoverOf(recentTracks)
    val nearTop by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }

    Box(modifier.fillMaxSize()) {
        // Cahaya digambar dari tepi layar paling atas (di belakang bilah status); daftarnya tetap mulai di bawah bilah status.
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
                // Animasi gulir (MvScrollFx): blok yang BARU masuk dari bawah layar karena digulir; blok yang sudah
                // terlihat saat halaman dibuka tampil penuh seperti biasa. Playlist favorit memakai stagger di kartunya.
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

/** Sebanyak ini blok pertama dipasang bertahap; cukup untuk mengisi layar. */
private const val STAGGERED_BLOCKS = 6

/**
 * Pemuatan Speed dial: tiga titik, bukan 9 kotak kerangka (tiap kotak = satu animasi tak berujung, lag parah di Beranda).
 * Tingginya mendekati blok Speed dial supaya daftar di bawahnya tak melompat jauh saat data masuk.
 */
@Composable
private fun SpeedDialSkeleton(gutter: androidx.compose.ui.unit.Dp) {
    MvLoadingDotsBlock(Modifier.padding(horizontal = gutter).padding(top = HomeBlockSpacing), height = 120.dp)
}
