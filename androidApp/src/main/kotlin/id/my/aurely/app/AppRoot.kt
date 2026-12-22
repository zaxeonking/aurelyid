package id.my.aurely.app

import id.my.aurely.app.designsystem.collectAsStateCached
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import id.my.aurely.app.appearance.AppearanceSync
import id.my.aurely.app.appearance.LauncherIcons
import id.my.aurely.shared.theme.splashColorsFor
import id.my.aurely.app.designsystem.MvOverlayHost
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.rememberMvFonts
import id.my.aurely.app.designsystem.rememberSystemReduceMotion
import id.my.aurely.app.designsystem.toThemeSettings
import id.my.aurely.app.shell.MvAppShell
import id.my.aurely.app.splash.MvSplashGate
import id.my.aurely.app.ui.image.CoverAccentSync
import id.my.aurely.app.ui.update.UpdateBanner
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.app.shell.RoutePlaceholder
import id.my.aurely.app.ui.player.CoverSwap
import id.my.aurely.app.ui.player.MovingCoverLayer
import id.my.aurely.app.ui.player.MvAmbientMode
import id.my.aurely.app.ui.player.VideoModePill
import id.my.aurely.app.ui.player.rememberVideoMode
import id.my.aurely.app.ui.player.MvFullPlayer
import android.widget.Toast
import id.my.aurely.app.R
import id.my.aurely.app.ui.player.MvLyricsPanel
import id.my.aurely.app.ui.player.rememberMiniLyricState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import id.my.aurely.app.ui.player.MvQueuePanel
import id.my.aurely.app.ui.player.rememberPlayerSheetState
import id.my.aurely.app.ui.player.rememberPlayerSheets
import id.my.aurely.app.ui.player.rememberPlayerTrackMenu
import id.my.aurely.app.ui.library.libraryNoticeText
import id.my.aurely.app.ui.library.rememberPlaylistSheets
import id.my.aurely.app.shell.rememberMvNavController
import id.my.aurely.app.shell.rememberShellPlayer
import id.my.aurely.app.ui.home.HomeActions
import id.my.aurely.app.ui.home.HomeScreen
import id.my.aurely.app.ui.library.LibraryActions
import id.my.aurely.app.ui.library.LibraryScreen
import id.my.aurely.app.ui.history.HistoryActions
import id.my.aurely.app.ui.history.HistoryScreen
import id.my.aurely.app.ui.recap.RecapActions
import id.my.aurely.app.ui.recap.RecapScreen
import id.my.aurely.app.ui.library.MyPlaylistActions
import id.my.aurely.app.ui.library.MyPlaylistScreen
import id.my.aurely.app.ui.search.BrowseScreen
import id.my.aurely.app.ui.search.SearchActions
import id.my.aurely.app.ui.search.SearchScreen
import id.my.aurely.app.ui.downloads.DownloadsActions
import id.my.aurely.app.ui.downloads.DownloadsScreen
import id.my.aurely.app.ui.settings.BackupScreen
import id.my.aurely.app.ui.settings.DownloadSettingsScreen
import id.my.aurely.app.ui.settings.EqualizerGraphScreen
import id.my.aurely.app.ui.settings.EqualizerScreen
import id.my.aurely.app.ui.settings.LegalScreen
import id.my.aurely.app.ui.settings.PlaybackSettingsScreen
import id.my.aurely.app.ui.settings.AccountSyncScreen
import id.my.aurely.app.ui.settings.PlaylistSettingsScreen
import id.my.aurely.app.ui.settings.SettingsHubScreen
import id.my.aurely.app.ui.settings.ThemeScreen
import id.my.aurely.app.ui.settings.UpdateScreen
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.NavFeatures
import id.my.aurely.shared.navigation.Overlay
import id.my.aurely.shared.navigation.SettingsSection

data class PendingLink(
    val route: AppRoute?,
    val openPlayer: Boolean,
    val openLyrics: Boolean = false,
    val togetherCode: String? = null,
)

@Composable
fun AppRoot(
    app: AurelyApp,
    pendingLink: PendingLink?,
    onLinkConsumed: () -> Unit,
) {
    val themeUi by app.themeModel.state.collectAsState()
    val coverAccent by app.themeModel.coverAccent.collectAsState()
    val fontUi by app.customFontModel.state.collectAsState()
    LaunchedEffect(app) { app.customFontModel.start() }
    val settings = remember(themeUi.theme) { themeUi.theme.toThemeSettings() }
    val reduceMotion = themeUi.reduceMotionPref || rememberSystemReduceMotion()
    val systemLight = !isSystemInDarkTheme()
    val splashColors = remember(themeUi.theme, systemLight) { splashColorsFor(themeUi.theme, systemLight) }
    val appContext = LocalContext.current
    val launcherIcons = remember(appContext) { LauncherIcons(appContext) }
    AppearanceSync(
        theme = themeUi.theme,
        iconFollows = themeUi.iconFollowsTheme,
        systemLight = systemLight,
        icons = launcherIcons,
    )
    MvTheme(
        settings = settings,
        dynamicAccentHex = coverAccent,
        reduceMotion = reduceMotion,
        fonts = rememberMvFonts(logger = app.logger, onSettled = app.startup::fontsSettled, custom = fontUi.choice),
    ) {
        MvSplashGate(
            colors = splashColors,
            onFinished = app.startup::splashSettled,
        ) {
        MvOverlayHost {
        id.my.aurely.app.ui.home.NotificationsHost()
        id.my.aurely.app.ui.settings.OfficialChatHost()
        id.my.aurely.app.ui.friends.FriendsHost()
        id.my.aurely.app.welcome.WelcomeGate(app = app) {
            val nav = rememberMvNavController(NavFeatures.Android, app.sessionSnapshot)
            val (player, playerActions) = rememberShellPlayer(app.playbackHost)
            val miniMode by app.playbackHost.miniMode.mode.collectAsState()
            val fullSheet = rememberPlayerSheetState()
            var ambientOpen by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(player == null) { if (player == null) ambientOpen = false }
            val shellSheets = rememberPlayerSheets(app.playbackHost)
            val queueSnapshot by app.playbackHost.snapshot.collectAsState()
            val context = androidx.compose.ui.platform.LocalContext.current
            val shareScope = androidx.compose.runtime.rememberCoroutineScope()
            val shareChooser = androidx.compose.ui.res.stringResource(R.string.share_card_chooser)
            val shareBrand = androidx.compose.ui.res.stringResource(R.string.share_card_brand)
            val shareLabel = androidx.compose.ui.res.stringResource(R.string.share_card_label)
            val shareFailed = androidx.compose.ui.res.stringResource(R.string.share_card_failed)

            id.my.aurely.app.designsystem.MvBlurCheckHost()
            LaunchedEffect(app) { app.equalizerModel.start() }
            LaunchedEffect(app) { app.updateModel.start() }
            DisposableEffect(app, context) {
                val lifecycle = (context as? LifecycleOwner)?.lifecycle
                val observer =
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_START) app.updateModel.onForeground()
                        if (event == Lifecycle.Event.ON_STOP) app.updateModel.onBackground()
                    }
                lifecycle?.addObserver(observer)
                onDispose {
                    lifecycle?.removeObserver(observer)
                    app.updateModel.onBackground()
                }
            }
            val updateUi by app.updateModel.state.collectAsState()
            val loginSyncUi by app.loginSyncFlow.ui.collectAsState()

            var lyricsRequested by remember { mutableStateOf(false) }
            LaunchedEffect(pendingLink) {
                val link = pendingLink ?: return@LaunchedEffect
                link.route?.let { nav.openLink(it) }
                link.togetherCode?.let { code ->
                    app.togetherModel.offerCode(code)
                    nav.openLink(AppRoute.Together)
                }
                if (link.openPlayer && player != null) {
                    if (link.openLyrics) lyricsRequested = true
                    nav.openOverlay(Overlay.FullPlayer)
                }
                onLinkConsumed()
            }

            val joinRoom by id.my.aurely.app.friends.Friends.joinRequest.collectAsState()
            LaunchedEffect(joinRoom) {
                val code = joinRoom ?: return@LaunchedEffect
                id.my.aurely.app.friends.Friends.joinRequest.value = null
                if (!app.togetherModel.inSession) {
                    app.togetherModel.dismiss()
                    app.togetherModel.joinRoom(code)
                }
                nav.openLink(AppRoute.Together)
            }

            val playerCover: (@Composable BoxScope.() -> Unit)? =
                remember(player?.coverUrl, player?.title, player?.artist) {
                    player?.let { p ->
                        val slot: @Composable BoxScope.() -> Unit = {
                            CoverImage(url = p.coverUrl, seed = p.title + p.artist)
                        }
                        slot
                    }
                }

            val playerForVideo = rememberUpdatedState(player)
            val videoTrack = queueSnapshot.state.currentTrack
            LaunchedEffect(Unit) { app.libraryModel.start() }
            val podcastPlaylistIds by app.libraryModel.podcastIds.collectAsState()
            val podcastIdentities by produceState(emptySet<String>(), podcastPlaylistIds) {
                app.userPlaylistRepository.playlistsShared
                    .map { list -> list.filter { it.id in podcastPlaylistIds }.flatMapTo(HashSet<String>()) { pl -> pl.tracks.map { id.my.aurely.shared.domain.playlist.trackIdentity(it) } } as Set<String> }
                    .distinctUntilChanged()
                    .flowOn(kotlinx.coroutines.Dispatchers.Default)
                    .collect { value = it }
            }
            val knownEpisodes by produceState(emptySet<String>(), videoTrack?.id?.value) { value = app.userPlaylistRepository.episodeIdentities() }
            val episodeTrackId: String? =
                remember(videoTrack?.id?.value, videoTrack?.externalUrl, knownEpisodes, podcastIdentities) {
                    val t = videoTrack ?: return@remember null
                    if (t.id.value.startsWith(id.my.aurely.shared.search.PODCAST_TRACK_PREFIX)) return@remember t.id.value
                    val identity = id.my.aurely.shared.domain.playlist.trackIdentity(t)
                    val isEpisode =
                        identity in knownEpisodes ||
                            identity in podcastIdentities
                    if (!isEpisode) return@remember null
                    val vid = t.externalUrl?.let { Regex("""[?&]v=([\w-]{11})""").find(it)?.groupValues?.get(1) }
                    id.my.aurely.shared.search.PODCAST_TRACK_PREFIX + (vid ?: (id.my.aurely.shared.search.PODCAST_APPLE_ID_MARK + "x"))
                }
            val offlineChanges by app.offlineVideos.changes.collectAsState()
            val offlineVideoId = remember(videoTrack?.id?.value, offlineChanges) { videoTrack?.let(app.offlineVideos::videoIdFor) }
            val videoMode =
                rememberVideoMode(
                    trackId = episodeTrackId ?: videoTrack?.id?.value.orEmpty(),
                    title = videoTrack?.title.orEmpty(),
                    artist = videoTrack?.artistText.orEmpty(),
                    durationSec = videoTrack?.durationSeconds,
                    session = app.youtubeSourceSet.session,
                    offline = app.offlineVideos,
                    offlineVideoId = offlineVideoId,
                )
            val videoForPlayer = if (videoTrack != null && videoMode.videoId != null) videoMode else null
            val videoPlaying by androidx.compose.runtime.rememberUpdatedState(player?.isPlaying == true)
            id.my.aurely.app.ui.player.VideoPlayerOwner(
                video = videoMode,
                positionMs = { (app.playbackHost.livePositionSeconds() * 1000).toLong() },
                isPlaying = { videoPlaying },
                speed = { app.playbackHost.effectiveSpeed() },
            )
            val videoTrackIsPodcast = episodeTrackId != null
            val videoLyric =
                rememberMiniLyricState(
                    host = app.playbackHost,
                    lyrics = app.lyricsHost,
                    track = videoTrack,
                    enabled = player != null && !videoTrackIsPodcast,
                )
            val canvasUrl =
                id.my.aurely.app.ui.image.rememberAnimatedCoverUrl(
                    title = videoTrack?.title.orEmpty(),
                    artist = videoTrack?.artistText.orEmpty(),
                    album = videoTrack?.album.orEmpty(),
                    durationSec = videoTrack?.durationSeconds,
                    spotifyUrl = videoTrack?.externalUrl,
                    repository = app.animatedCovers,
                )
            val miniCanvasInstant = remember { mutableStateOf(false) }
            LaunchedEffect(videoTrack?.id?.value) { miniCanvasInstant.value = false }
            LaunchedEffect(fullSheet) {
                snapshotFlow { fullSheet.progress > 0.001f }.collect { open -> if (open) miniCanvasInstant.value = true }
            }
            val miniCoverKey = player?.title.orEmpty() + "\u0000" + player?.artist.orEmpty()
            val miniPlayerCover: (@Composable BoxScope.() -> Unit)? =
                playerCover?.let { still ->
                    val slot: @Composable BoxScope.() -> Unit = {
                        CoverSwap(miniCoverKey) {
                            still()
                            MovingCoverLayer(
                                video = videoForPlayer,
                                canvasUrl = canvasUrl,
                                isPlaying = { videoPlaying },
                                canvasActive = id.my.aurely.app.ui.player.LocalMiniCanvasActive.current,
                                canvasSettleMs = if (miniCanvasInstant.value) 0L else id.my.aurely.app.ui.image.CANVAS_SETTLE_MS,
                            )
                        }
                    }
                    slot
                }
            val fullPlayerCover: (@Composable BoxScope.() -> Unit)? =
                playerCover?.let { still ->
                    val slot: @Composable BoxScope.() -> Unit = {
                        still()
                        if (id.my.aurely.app.ui.player.LocalFlightMotion.current) {
                            MovingCoverLayer(
                                video = videoForPlayer,
                                canvasUrl = canvasUrl,
                                isPlaying = { videoPlaying },
                                canvasSettleMs = 0L,
                            )
                        }
                        if (videoForPlayer != null && canvasUrl == null) VideoModePill(videoForPlayer)
                    }
                    slot
                }

            CoverAccentSync(
                coverUrl = player?.coverUrl,
                enabled = themeUi.theme.dynamicAccent,
                onAccent = app.themeModel::setCoverAccent,
            )

            val shareOverlays = id.my.aurely.app.designsystem.LocalMvOverlays.current
            val shareSheetTitle = androidx.compose.ui.res.stringResource(R.string.sharelink_song_sheet_title)
            val shareSong: (id.my.aurely.shared.domain.track.Track) -> Unit =
                remember(app, shareOverlays, shareSheetTitle) {
                    { t ->
                        app.shareLinkModel.openSong(t)
                        shareOverlays.showSheet(shareSheetTitle) { close ->
                            id.my.aurely.app.ui.library.ShareLinkSheet(app.shareLinkModel, close)
                        }
                    }
                }
            val shareCurrent: () -> Unit = { queueSnapshot.state.currentTrack?.let(shareSong) }
            var playerNotice by remember { mutableStateOf<id.my.aurely.shared.library.LibraryNotice?>(null) }
            playerNotice?.let { n ->
                val noticeText = libraryNoticeText(n)
                LaunchedEffect(n) {
                    Toast.makeText(context, noticeText, Toast.LENGTH_SHORT).show()
                    playerNotice = null
                }
            }
            val playerPlaylistSheets = rememberPlaylistSheets(app.playlistPickerModel) { playerNotice = it }
            val openPlayerMenu =
                rememberPlayerTrackMenu(
                    host = app.playbackHost,
                    lyrics = app.lyricsHost,
                    sheets = shellSheets,
                    playlistSheets = playerPlaylistSheets,
                    menuContext = app.searchModel::menuContext,
                    addToQueue = { t, pos -> app.searchModel.addToQueue(t, pos) },
                    download = { t, notice -> app.searchModel.downloadTrack(t, notice) },
                    onShare = shareCurrent,
                    onNotice = { playerNotice = it },
                    isEpisode = { t -> episodeTrackId != null && t.id == videoTrack?.id || t.id.value.startsWith(id.my.aurely.shared.search.PODCAST_TRACK_PREFIX) },
                )

            LaunchedEffect(app) { app.homeModel.speedDial?.restore() }

            val openAnyTrackMenu =
                id.my.aurely.app.ui.search.rememberSearchTrackMenu(
                    model = app.searchModel,
                    sheets = playerPlaylistSheets,
                    playTracks = { tracks, index -> app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index)) },
                    startRadio = app.playbackHost::startRadio,
                    onNotice = { playerNotice = it },
                    speedDial = app.homeModel.speedDial,
                    shareSong = shareSong,
                )

            val likedLabel = androidx.compose.ui.res.stringResource(id.my.aurely.app.R.string.saved_liked_name)
            val downloadsLabel = androidx.compose.ui.res.stringResource(id.my.aurely.app.R.string.nav_downloads)
            val trackIndexes by produceState(
                id.my.aurely.shared.library.TrackPlaylistIndex.Empty to id.my.aurely.shared.library.TrackPlaylistIndex.Empty,
                app, likedLabel, downloadsLabel,
            ) {
                kotlinx.coroutines.flow
                    .combine(
                        app.userPlaylistRepository.playlistsShared,
                        app.libraryRepository.savedPlaylists(),
                        app.downloadRepository.downloads().distinctUntilChangedBy { list -> list.map { it.key } },
                    ) { mine, saved, downloaded ->
                        val collections = saved.map { it.playlist.title to it.playlist.tracks }
                        id.my.aurely.shared.library.buildTrackPlaylistIndex(mine, collections) to
                            id.my.aurely.shared.library.buildTrackPlaylistIndex(
                                mine,
                                collections,
                                likedName = likedLabel,
                                extras = listOf(downloadsLabel to downloaded.map { it.track }),
                            )
                    }.conflate()
                    .flowOn(kotlinx.coroutines.Dispatchers.Default)
                    .collect { value = it }
            }
            val trackPlaylistIndex = trackIndexes.first
            val savedAnywhereIndex = trackIndexes.second

            androidx.compose.runtime.CompositionLocalProvider(
                id.my.aurely.app.ui.LocalTrackMenu provides openAnyTrackMenu,
                id.my.aurely.app.ui.LocalLinkPins provides app.linkPins,
                id.my.aurely.app.ui.LocalTrackPlaylists provides trackPlaylistIndex,
                id.my.aurely.app.ui.LocalTrackSavedAnywhere provides savedAnywhereIndex,
                id.my.aurely.app.ui.image.LocalCoverFallback provides app.coverFallback,
                id.my.aurely.app.ui.image.LocalAnimatedCovers provides app.animatedCovers,
                id.my.aurely.app.ui.image.LocalMusicVideoFinder provides app.musicVideoFinder,
            ) {
            val miniLyric =
                rememberMiniLyricState(
                    host = app.playbackHost,
                    lyrics = app.lyricsHost,
                    track = queueSnapshot.state.currentTrack,
                    enabled = player != null && !miniMode.collapsed && !videoTrackIsPodcast,
                )

            val videoOffer by app.videoOffer.collectAsState()
            videoOffer?.let { offer ->
                id.my.aurely.app.designsystem.MvConfirmDialog(
                    title = androidx.compose.ui.res.stringResource(R.string.video_offline_title),
                    message =
                        if (offer.count > 1) {
                            androidx.compose.ui.res.stringResource(R.string.video_offline_message_many, offer.count)
                        } else {
                            androidx.compose.ui.res.stringResource(R.string.video_offline_message, offer.title)
                        },
                    confirmText = androidx.compose.ui.res.stringResource(R.string.video_offline_confirm),
                    dismissText = androidx.compose.ui.res.stringResource(R.string.video_offline_skip),
                    danger = false,
                    onConfirm = { offer.answer.complete(true) },
                    onDismiss = { offer.answer.complete(false) },
                )
            }

            val guestExit by app.playbackHost.guestExitRequest.collectAsState()
            val togetherStatus by app.togetherModel.status.collectAsState()
            guestExit?.let { request ->
                val roomCode =
                    when (val st = togetherStatus) {
                        is id.my.aurely.shared.together.TogetherStatus.InRoom -> st.code
                        is id.my.aurely.shared.together.TogetherStatus.Reconnecting -> st.code
                        else -> null
                    }
                val roomName = roomCode?.let { id.my.aurely.app.ui.together.displayRoomCode(it) }.orEmpty()
                id.my.aurely.app.designsystem.MvConfirmDialog(
                    title = androidx.compose.ui.res.stringResource(R.string.together_exit_title),
                    message = androidx.compose.ui.res.stringResource(R.string.together_exit_message, roomName),
                    confirmText = androidx.compose.ui.res.stringResource(R.string.together_exit_confirm),
                    dismissText = androidx.compose.ui.res.stringResource(R.string.together_exit_cancel),
                    onConfirm = {
                        app.playbackHost.clearGuestExitRequest()
                        app.togetherModel.leave()
                        request.proceed()
                    },
                    onDismiss = { app.playbackHost.clearGuestExitRequest() },
                )
            }

            MvAppShell(
                nav = nav,
                player = player,
                lyricLine = { miniLyric.value },
                miniCover = miniPlayerCover,
                userPlayTick = app.playbackHost.userPlayTick.collectAsState().value,
                playerActions = playerActions,
                miniMode = miniMode,
                onMiniCollapsedChange = app.playbackHost::setMiniCollapsed,
                onMiniSideChange = app.playbackHost::setMiniSide,
                sheet = fullSheet,
                fullPlayer = { close, sheet, gate ->
                    if (player != null) {
                        val likedIdentities by remember(app) { app.userPlaylistRepository.likedIdentities }.collectAsStateCached("app.liked.ids", emptySet<String>())
                        val likedTrack = queueSnapshot.state.currentTrack
                        val currentLiked =
                            remember(likedIdentities, likedTrack) {
                                likedTrack != null && id.my.aurely.shared.domain.playlist.trackIdentity(likedTrack) in likedIdentities
                            }
                        MvFullPlayer(
                            host = app.playbackHost,
                            player = player,
                            actions = playerActions,
                            cover = fullPlayerCover,
                            video = videoForPlayer,
                            videoBackdrop = playerCover,
                            videoLyric = if (!videoTrackIsPodcast) videoLyric.value else null,
                            canvasUrl = canvasUrl,
                            lyricsEnabled = !videoTrackIsPodcast,
                            sheets = shellSheets,
                            sheet = sheet,
                            onClose = close,
                            openLyricsRequested = lyricsRequested,
                            onOpenLyricsHandled = { lyricsRequested = false },
                            onOpenQueue = { nav.openOverlay(Overlay.Queue) },
                            onShare = shareCurrent,
                            onMore = { queueSnapshot.state.currentTrack?.let(openPlayerMenu) },
                            liked = currentLiked,
                            onToggleLike = {
                                likedTrack?.let { t -> shareScope.launch { playerNotice = app.searchModel.toggleLike(t) } }
                            },
                            onOpenEqualizer = {
                                close(0f)
                                nav.navigate(AppRoute.Settings(SettingsSection.Equalizer))
                            },
                            onOpenTogether = {
                                close(0f)
                                nav.navigate(AppRoute.Together)
                            },
                            onOpenArtist = { name ->
                                shareScope.launch {
                                    val hits =
                                        kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                                            runCatching { app.searchModel.artistMatches(name) }.getOrDefault(emptyList())
                                        }.orEmpty()
                                    val hit = hits.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: hits.firstOrNull()
                                    app.searchModel.open(
                                        if (hit != null) id.my.aurely.shared.home.ArtistOpen.Profile(hit)
                                        else id.my.aurely.shared.home.ArtistOpen.ByName(name),
                                    )
                                    close(0f)
                                    nav.navigate(AppRoute.Search())
                                }
                            },
                            onOpenAmbient = { ambientOpen = true },
                            gate = gate,
                            lyrics = { mod ->
                                val current = queueSnapshot.state.currentTrack
                                if (current != null) {
                                    MvLyricsPanel(app.playbackHost, app.lyricsHost, current, mod)
                                }
                            },
                        )
                    }
                },
                queue = { close ->
                    val roomStatus by app.togetherModel.status.collectAsState()
                    val roomQueue by app.togetherModel.queueView.collectAsState()
                    val roomPlaying by app.togetherModel.nowPlayingActive.collectAsState()
                    val roomView = roomQueue
                    val guestInRoom = (roomStatus as? id.my.aurely.shared.together.TogetherStatus.InRoom)?.role == id.my.aurely.shared.together.TogetherRole.Guest
                    val coverSlot: (id.my.aurely.shared.domain.track.Track) -> (@Composable BoxScope.() -> Unit)? = { t ->
                        val slot: @Composable BoxScope.() -> Unit = {
                            CoverImage(url = t.coverUrl, seed = t.title + t.artistText, title = t.title, artist = t.artistText)
                        }
                        slot
                    }
                    if (guestInRoom && roomView != null) {
                        id.my.aurely.app.ui.player.MvTogetherQueuePanel(
                            nowPlaying = roomView.nowPlaying?.toTrack(),
                            upcoming = roomView.upcoming.map { it.toTrack() },
                            playing = roomPlaying,
                            onClose = close,
                            cover = coverSlot,
                        )
                    } else
                    MvQueuePanel(
                        snapshot = queueSnapshot,
                        dispatch = app.playbackHost::dispatch,
                        onClose = close,
                        cover = { t ->
                            val slot: @Composable BoxScope.() -> Unit = {
                                CoverImage(url = t.coverUrl, seed = t.title + t.artistText, title = t.title, artist = t.artistText)
                            }
                            slot
                        },
                    )
                },
            ) { route, padding ->
                Box(Modifier.fillMaxSize()) {
                androidx.compose.runtime.CompositionLocalProvider(
                    id.my.aurely.app.designsystem.LocalMvGlassPopups provides (route is AppRoute.Settings),
                ) {
                if (route == AppRoute.Home) {
                    val snapshot by app.playbackHost.snapshot.collectAsState()
                    val actions =
                        remember(app, nav) {
                            HomeActions(
                                startRadio = app.playbackHost::startRadio,
                                navigate = { route ->
                                    if (route == AppRoute.Search()) app.searchModel.requestFocus()
                                    nav.navigate(route)
                                },
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                openArtist = { app.searchModel.open(it) },
                                loadSavedPlaylist = { app.searchModel.loadSaved(it) },
                                openSaved = { playlist ->
                                    app.searchModel.openSaved(playlist)
                                    nav.navigate(AppRoute.Search())
                                },
                                rememberHint = { view, id, hint -> app.searchModel.hints.put(view, id, hint) },
                            )
                        }
                    val playerSheets = rememberPlayerSheets(app.playbackHost)
                    val sleepEndsAt by app.playbackHost.sleepTimer.endsAtMs.collectAsState()
                    val sleepActive = sleepEndsAt != null || snapshot.queueState.stopAfterTrack
                    HomeScreen(
                        model = app.homeModel,
                        features = nav.features,
                        playbackStatus = snapshot.state.status,
                        currentTrack = snapshot.state.currentTrack,
                        contentPadding = padding,
                        actions = actions,
                        scrollToTopTick = nav.reselectTick,
                        onSleepTimer = playerSheets::sleepTimer,
                        sleepTimerActive = sleepActive,
                    )
                } else if (route is AppRoute.Search) {
                    val snapshot by app.playbackHost.snapshot.collectAsState()
                    val searchScope = androidx.compose.runtime.rememberCoroutineScope()
                    val actions =
                        remember(app, nav, shareSong) {
                            SearchActions(
                                navigate = nav::navigate,
                                up = nav::up,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                startRadio = app.playbackHost::startRadio,
                                shareSong = shareSong,
                                openPlayer = { nav.openOverlay(Overlay.FullPlayer) },
                                playTrackAt = { track, lineSeconds ->
                                    searchScope.launch {
                                        val settings = app.lyricsHost.settings
                                        val offset = settings.offset(settings.offsetKey(track))
                                        val start = id.my.aurely.shared.domain.lyrics.lyricJumpSeconds(lineSeconds, offset)
                                        app.playbackHost.dispatch(UserAction.PlayQueue(listOf(track), 0, startAtSeconds = start))
                                    }
                                },
                            )
                        }
                    SearchScreen(
                        model = app.searchModel,
                        route = route,
                        features = nav.features,
                        playbackStatus = snapshot.state.status,
                        currentTrack = snapshot.state.currentTrack,
                        contentPadding = padding,
                        actions = actions,
                        tools = app.playlistToolsModel,
                        picker = app.playlistPickerModel,
                        isOnline = app.networkStatus::isOnline,
                        scrollToTopTick = nav.reselectTick,
                    )
                } else if (route == AppRoute.Browse) {
                    val snapshot by app.playbackHost.snapshot.collectAsState()
                    LaunchedEffect(Unit) { app.libraryModel.start() }
                    val albumIds by app.libraryModel.albumIds.collectAsState()
                    val actions =
                        remember(app, nav) {
                            SearchActions(
                                navigate = nav::navigate,
                                up = nav::up,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                            )
                        }
                    BrowseScreen(
                        model = app.searchModel,
                        playbackStatus = snapshot.state.status,
                        currentTrack = snapshot.state.currentTrack,
                        contentPadding = padding,
                        actions = actions,
                        scrollToTopTick = nav.reselectTick,
                        albumIds = albumIds,
                        onMoveAlbumBack = { id -> app.libraryModel.setAlbum(id, false) },
                    )
                } else if (route == AppRoute.Together) {
                    id.my.aurely.app.ui.together.TogetherScreen(
                        model = app.togetherModel,
                        contentPadding = padding,
                        up = nav::up,
                        onOpenQueue = { nav.openOverlay(Overlay.Queue) },
                        onOpenPlayer = { nav.openOverlay(Overlay.FullPlayer) },
                        sheet = fullSheet,
                        movingCover = {
                            MovingCoverLayer(
                                video = videoForPlayer,
                                canvasUrl = canvasUrl,
                                isPlaying = { videoPlaying },
                                canvasSettleMs = 0L,
                            )
                        },
                    )
                } else if (route == AppRoute.Podcasts) {
                    androidx.compose.runtime.LaunchedEffect(Unit) { app.podcastAutoUpdater.updateAll() }
                    id.my.aurely.app.ui.library.PodcastsScreen(
                        model = app.libraryModel,
                        picker = app.playlistPickerModel,
                        contentPadding = padding,
                        navigate = nav::navigate,
                        up = nav::up,
                    )
                } else if (route == AppRoute.Library) {
                    val actions =
                        remember(app, nav) {
                            LibraryActions(
                                navigate = nav::navigate,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                openSaved = { playlist ->
                                    app.searchModel.openSaved(playlist)
                                    nav.navigate(AppRoute.Search())
                                },
                                links = app.playlistLinkModel,
                                shareLinks = app.shareLinkModel,
                            )
                        }
                    val accountModel = app.accountSyncModel
                    LaunchedEffect(Unit) { accountModel.refresh() }
                    LibraryScreen(
                        accounts = accountModel.ui.collectAsState().value.rows,
                        model = app.libraryModel,
                        picker = app.playlistPickerModel,
                        contentPadding = padding,
                        actions = actions,
                        scrollToTopTick = nav.reselectTick,
                    )
                } else if (route == AppRoute.History) {
                    val actions =
                        remember(app, nav) {
                            HistoryActions(
                                up = nav::up,
                                navigate = nav::navigate,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                startRadio = app.playbackHost::startRadio,
                            )
                        }
                    HistoryScreen(
                        model = app.historyModel,
                        picker = app.playlistPickerModel,
                        contentPadding = padding,
                        actions = actions,
                    )
                } else if (route == AppRoute.Recap) {
                    val actions =
                        remember(app, nav) {
                            val discoverySaver = id.my.aurely.shared.history.DiscoveryPlaylistSaver(app.userPlaylistRepository)
                            RecapActions(
                                up = nav::up,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                saveDiscoveries = discoverySaver::save,
                            )
                        }
                    RecapScreen(
                        model = app.recapModel,
                        contentPadding = padding,
                        actions = actions,
                    )
                } else if (route is AppRoute.RemoteLibrary) {
                    val followedArtists by app.followedArtistsModel.list.collectAsState()
                    LaunchedEffect(Unit) { app.followedArtistsModel.start() }
                    id.my.aurely.app.ui.library.RemoteLibraryScreen(
                        provider = route.provider,
                        model = app.remoteLibraryModel,
                        tools = app.playlistToolsModel,
                        picker = app.playlistPickerModel,
                        followed = followedArtists,
                        onToggleFollow = { app.followedArtistsModel.toggle(it) },
                        isOnline = { app.networkStatus.isOnline() },
                        contentPadding = padding,
                        onUp = nav::up,
                        onConnect = { nav.navigate(AppRoute.Settings(SettingsSection.Accounts)) },
                    )
                } else if (route is AppRoute.MyPlaylist) {
                    val actions =
                        remember(app, nav, shareSong) {
                            MyPlaylistActions(
                                shareSong = shareSong,
                                up = nav::up,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                togglePlayPause = { app.playbackHost.dispatch(UserAction.TogglePlayPause) },
                                startRadio = app.playbackHost::startRadio,
                                radioNothingFound = app.playbackHost.radioNothingFound,
                            )
                        }
                    val playerSnapshot by app.playbackHost.snapshot.collectAsState()
                    MyPlaylistScreen(
                        playback = playerSnapshot.state,
                        model = app.myPlaylistModel,
                        picker = app.playlistPickerModel,
                        tools = app.playlistToolsModel,
                        id = route.id,
                        contentPadding = padding,
                        actions = actions,
                        links = app.playlistLinkModel,
                        shareLinks = app.shareLinkModel,
                        shuffleOn = playerSnapshot.queueState.shuffle,
                        onOpenAccounts = { nav.navigate(AppRoute.Settings(SettingsSection.Accounts)) },
                    )
                } else if (route is AppRoute.ImportShare) {
                    id.my.aurely.app.ui.library.ImportShareScreen(
                        model = app.importShareModel,
                        code = route.code,
                        contentPadding = padding,
                        onUp = nav::up,
                        onPlay = { tracks -> app.playbackHost.dispatch(UserAction.PlayQueue(tracks, 0)) },
                        onOpenPlaylist = { id -> nav.navigate(AppRoute.MyPlaylist(id)) },
                    )
                } else if (route == AppRoute.Downloads) {
                    val actions =
                        remember(app, nav) {
                            DownloadsActions(
                                navigate = nav::navigate,
                                playTracks = { tracks, index ->
                                    app.playbackHost.dispatch(UserAction.PlayQueue(tracks, index))
                                },
                                coverOf = app::downloadCoverUri,
                            )
                        }
                    val playerSnapshot by app.playbackHost.snapshot.collectAsState()
                    DownloadsScreen(
                        model = app.downloadsModel,
                        local = app.localFolderModel,
                        picker = app.playlistPickerModel,
                        tools = app.playlistToolsModel,
                        contentPadding = padding,
                        actions = actions,
                        scrollToTopTick = nav.reselectTick,
                        playback = playerSnapshot.state,
                        onTogglePlayPause = { app.playbackHost.dispatch(UserAction.TogglePlayPause) },
                    )
                } else if (route == AppRoute.Settings()) {
                    val accountModel = app.accountSyncModel
                    LaunchedEffect(Unit) { accountModel.refresh() }
                    SettingsHubScreen(
                        contentPadding = padding,
                        onOpen = { section -> nav.navigate(AppRoute.Settings(section)) },
                        accounts = accountModel.ui.collectAsState().value.rows,
                        accountModel = accountModel,
                        onManageProvider = { p -> nav.navigate(AppRoute.RemoteLibrary(p)) },
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Backup)) {
                    BackupScreen(model = app.backupModel, contentPadding = padding, onUp = nav::up)
                } else if (route == AppRoute.Settings(SettingsSection.Privacy)) {
                    LegalScreen(doc = id.my.aurely.shared.legal.LegalDocs.Privacy, contentPadding = padding, onUp = nav::up)
                } else if (route == AppRoute.Settings(SettingsSection.Terms)) {
                    LegalScreen(doc = id.my.aurely.shared.legal.LegalDocs.Terms, contentPadding = padding, onUp = nav::up)
                } else if (route == AppRoute.Settings(SettingsSection.Downloads)) {
                    DownloadSettingsScreen(
                        model = app.downloadSettingsModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Playback)) {
                    PlaybackSettingsScreen(
                        model = app.playbackSettingsModel,
                        extrasModel = app.notificationExtrasModel,
                        pushModel = app.pushSettingsModel,
                        lyricModel = app.lyricProviderModel,
                        scrobbleModel = app.scrobbleSettingsModel,
                        castModel = app.playbackHost.castSettingsModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Equalizer)) {
                    EqualizerScreen(
                        model = app.equalizerModel,
                        contentPadding = padding,
                        onUp = nav::up,
                        onOpenGraph = { nav.navigate(AppRoute.Settings(SettingsSection.EqualizerGraph)) },
                    )
                } else if (route == AppRoute.Settings(SettingsSection.EqualizerGraph)) {
                    EqualizerGraphScreen(
                        model = app.equalizerModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Update)) {
                    UpdateScreen(
                        model = app.updateModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Theme)) {
                    ThemeScreen(
                        model = app.themeModel,
                        fontModel = app.customFontModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Playlist)) {
                    PlaylistSettingsScreen(
                        model = app.playlistSettingsModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Profile)) {
                    id.my.aurely.app.ui.settings.AccountScreen(
                        model = app.accountAuthModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else if (route == AppRoute.Settings(SettingsSection.Accounts)) {
                    AccountSyncScreen(
                        model = app.accountSyncModel,
                        authModel = app.accountAuthModel,
                        contentPadding = padding,
                        onUp = nav::up,
                    )
                } else {
                    RoutePlaceholder(
                        route = route,
                        contentPadding = padding,
                        onUp = nav::up,
                        onNavigate = nav::navigate,
                    )
                }
                }
                id.my.aurely.app.ui.image.GuestUpgradeDialog(app)
                }
            }

            Box(Modifier.fillMaxSize()) {
                id.my.aurely.app.ui.update.LoginSyncTopBar(ui = loginSyncUi, modifier = Modifier.align(Alignment.TopCenter))
            }

            Box(Modifier.fillMaxSize()) {
                val bannerInset = Modifier.statusBarsPadding()
                val onUpdateScreen = nav.top == AppRoute.Settings(SettingsSection.Update)
                if (!onUpdateScreen) {
                    UpdateBanner(
                        state = updateUi,
                        model = app.updateModel,
                        modifier = Modifier.align(Alignment.TopCenter).then(bannerInset),
                    )
                }
                id.my.aurely.app.ui.update.LoginSyncBanner(
                    ui = loginSyncUi,
                    flow = app.loginSyncFlow,
                    suppressed = updateUi.bannerVisible && updateUi.release != null && !onUpdateScreen,
                    modifier = Modifier.align(Alignment.TopCenter).then(bannerInset),
                )
                val phoneHot by app.thermalMonitor.hot.collectAsState(initial = false)
                val otherBannerShown =
                    (updateUi.bannerVisible && updateUi.release != null && !onUpdateScreen) ||
                        loginSyncUi.phase != id.my.aurely.app.sync.LoginSyncPhase.Idle
                id.my.aurely.app.thermal.ThermalWarningBanner(
                    hot = phoneHot && !otherBannerShown,
                    modifier = Modifier.align(Alignment.TopCenter).then(bannerInset),
                )
            }

            if (videoForPlayer != null && videoForPlayer.fullscreen && videoForPlayer.wantVideo && player != null) {
                val videoLocked by app.togetherModel.guestLocked.collectAsState()
                id.my.aurely.app.ui.player.MvVideoFullscreen(
                    video = videoForPlayer,
                    title = player.title,
                    subtitle = player.artist,
                    isPlaying = player.isPlaying,
                    positionMs = player.positionMs,
                    durationMs = player.durationMs,
                    onPlayPause = playerActions.onPlayPause,
                    onSeek = playerActions.onSeek,
                    onPrevious = playerActions.onPrevious,
                    onNext = playerActions.onNext,
                    locked = videoLocked,
                )
            }

            val ambientMotion = MvTheme.motion
            androidx.compose.animation.AnimatedVisibility(
                visible = ambientOpen && player != null,
                modifier = Modifier.fillMaxSize(),
                enter =
                    if (ambientMotion.reduce) {
                        androidx.compose.animation.EnterTransition.None
                    } else {
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, easing = ambientMotion.standard)) +
                            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(300, easing = ambientMotion.standard), initialScale = 1.06f)
                    },
                exit =
                    if (ambientMotion.reduce) {
                        androidx.compose.animation.ExitTransition.None
                    } else {
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200, easing = ambientMotion.standard)) +
                            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(240, easing = ambientMotion.standard), targetScale = 1.04f)
                    },
            ) {
                if (player != null) {
                    val ambientLyric =
                        id.my.aurely.app.ui.player.rememberAmbientLyricWindow(
                            host = app.playbackHost,
                            lyrics = app.lyricsHost,
                            track = queueSnapshot.state.currentTrack,
                            enabled = true,
                        )
                    val ambientBoost by app.playbackHost.volumeBoost.ui.collectAsState()
                    MvAmbientMode(
                        boost = ambientBoost,
                        onBoostChange = null,
                        lyric = ambientLyric,
                        player = player,
                        actions = playerActions,
                        hasPrevious = queueSnapshot.queueState.hasPrevious,
                        hasNext = queueSnapshot.queueState.hasNext,
                        cover = playerCover,
                        onClose = { ambientOpen = false },
                    )
                }
            }
            }
        }
        }
        }
    }
}
