package id.my.aurely.app.ui.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import id.my.aurely.app.designsystem.mvAnimatedColor
import id.my.aurely.app.designsystem.mvPressScale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.statusBars
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import id.my.aurely.app.ui.together.TogetherNoticeLine
import id.my.aurely.app.ui.together.rememberTogetherNotice
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvMarqueeText
import id.my.aurely.app.designsystem.MvDarkScope
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvIconFx
import id.my.aurely.app.designsystem.mvIconFx
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.app.shell.ShellPlayerActions
import id.my.aurely.app.shell.ShellPlayerUi
import id.my.aurely.app.ui.image.AnimatedCoverStage
import id.my.aurely.app.ui.image.CANVAS_SETTLE_MS
import id.my.aurely.app.ui.image.CoverAccentSync
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.playerui.SHEET_HANDOFF_AT
import id.my.aurely.shared.playerui.CoverBox
import id.my.aurely.shared.playerui.FullDragFrame
import id.my.aurely.shared.playerui.FullDragRelease
import id.my.aurely.shared.playerui.FullSheetDrag
import id.my.aurely.shared.playerui.coverFadeAlpha
import id.my.aurely.shared.playerui.coverFlight
import id.my.aurely.shared.playerui.fullBackdropAlpha
import id.my.aurely.shared.playerui.fullBgAlpha
import id.my.aurely.shared.playerui.fullItemReveal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private object Stage {
    const val Header = 0
    const val Art = 1
    const val Title = 2
    const val Seek = 3
    const val Controls = 4
    const val Tools = 5
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MvFullPlayer(
    host: PlaybackHost,
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    sheets: PlayerSheets,
    sheet: PlayerSheetState,
    onClose: (velocity: Float) -> Unit,
    openLyricsRequested: Boolean = false,
    onOpenLyricsHandled: () -> Unit = {},
    onOpenQueue: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit = onShare,
    onOpenEqualizer: () -> Unit = {},
    onOpenTogether: () -> Unit = {},
    onOpenAmbient: () -> Unit = {},
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    gate: FullGestureGate,
    lyrics: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    video: VideoModeState? = null,
    videoBackdrop: (@Composable BoxScope.() -> Unit)? = null,
    videoLyric: MiniLyric? = null,
    canvasUrl: String? = null,
    lyricsEnabled: Boolean = true,
) {
    val c = MvTheme.colors
    var coverHex by remember { mutableStateOf<String?>(null) }
    CoverAccentSync(coverUrl = player.coverUrl, enabled = true, onAccent = { coverHex = it })
    val coverTint = animateColorAsState(
        coverHex?.toCoverTint() ?: c.accent,
        if (MvTheme.motion.reduce) snap() else MvTheme.motion.effects(),
        label = "coverTint",
    )
    val snapshot by host.snapshot.collectAsState()
    val queueState = snapshot.queueState
    val sleepEndsAt by host.sleepTimer.endsAtMs.collectAsState()
    val togetherModel = (androidx.compose.ui.platform.LocalContext.current.applicationContext as id.my.aurely.app.AurelyApp).togetherModel
    val guestLocked by togetherModel.guestLocked.collectAsState()
    val togetherStatus by togetherModel.status.collectAsState()
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    var fullLyrics by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openLyricsRequested) {
        if (openLyricsRequested) {
            if (lyricsEnabled) lyricsOpen = true
            onOpenLyricsHandled()
        }
    }
    LaunchedEffect(lyricsEnabled) { if (!lyricsEnabled) lyricsOpen = false }
    val lyricsEnabledNow by androidx.compose.runtime.rememberUpdatedState(lyricsEnabled)
    androidx.compose.runtime.DisposableEffect(Unit) {
        LyricsSourceUi.showLyrics = { if (lyricsEnabledNow) lyricsOpen = true }
        onDispose { LyricsSourceUi.showLyrics = null }
    }
    LaunchedEffect(lyricsOpen) { if (!lyricsOpen) fullLyrics = false }
    val videoStage = video != null && video.wantVideo && !lyricsOpen
    val wantVideoNow = video?.wantVideo == true
    val swapInPlace = remember(wantVideoNow) { wantVideoNow && Snapshot.withoutReadObservation { sheet.progress } >= SHEET_SETTLED_AT }
    var stageLatched by remember { mutableStateOf(false) }
    LaunchedEffect(videoStage) {
        if (videoStage && !stageLatched) {
            snapshotFlow { sheet.progress }.first { it >= STAGE_LATCH_AT }
            stageLatched = true
        }
    }
    val videoReveal =
        animateFloatAsState(
            if (videoStage && stageLatched && video?.frameShown == true) 1f else 0f,
            if (MvTheme.motion.reduce) snap() else tween(480, easing = MvTheme.motion.standard),
            label = "videoReveal",
        )
    val videoCovered by remember { androidx.compose.runtime.derivedStateOf { videoReveal.value >= 0.995f } }
    val flagshipContent = !(videoStage && (!swapInPlace || videoCovered))
    val playerNow = rememberUpdatedState(player)
    val exitFull: () -> Unit = { fullLyrics = false }
    val fsState = animateFloatAsState(
        if (fullLyrics && lyricsOpen) 1f else 0f,
        if (MvTheme.motion.reduce) snap() else MvTheme.motion.spatial(),
        label = "fullLyricsProgress",
    )
    val fsP: () -> Float = { fsState.value }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val focus = remember { FocusRequester() }
    val closeNow by rememberUpdatedState(onClose)

    val coverScope = rememberCoroutineScope()
    var coverDragPx by remember { mutableFloatStateOf(0f) }
    var coverDragJob by remember { mutableStateOf<Job?>(null) }
    val coverTrackKey = player.title + "\u0000" + player.artist
    val goNext: () -> Unit = { actions.onNext() }
    val goPrevious: () -> Unit = { actions.onPrevious() }
    val thumbCover: (@Composable BoxScope.() -> Unit)? =
        (videoBackdrop ?: cover)?.let { still ->
            val slot: @Composable BoxScope.() -> Unit = {
                CoverSwap(coverTrackKey) {
                    still()
                    MovingCoverLayer(
                        video = video,
                        canvasUrl = canvasUrl,
                        isPlaying = { playerNow.value.isPlaying },
                        canvasSettleMs = 0L,
                    )
                }
            }
            slot
        }
    val releaseCover: () -> Unit = {
        coverDragJob?.cancel()
        coverDragJob = coverScope.launch {
            animate(coverDragPx, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { v, _ -> coverDragPx = v }
        }
    }

    val lyricsReduce = MvTheme.motion.reduce
    val lyricsCloseConn = remember(sheet, lyricsReduce) {
        object : NestedScrollConnection {
            var active = false
            fun travel(): Float = if (sheet.travelPx > 0f) sheet.travelPx else sheet.fallbackTravelPx.takeIf { it > 0f } ?: 1f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!active || source != NestedScrollSource.Drag || available.y >= 0f) return Offset.Zero
                val t = travel()
                val p = sheet.progress
                val np = (p - available.y / t).coerceAtMost(1f)
                sheet.dragTo(np)
                return Offset(0f, (p - np) * t)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag || available.y <= 0f) return Offset.Zero
                if (!active) {
                    if (sheet.closing || sheet.isAnimating || sheet.progress < 1f) return Offset.Zero
                    active = true
                }
                sheet.dragTo(sheet.progress - available.y / travel())
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!active) return Velocity.Zero
                active = false
                val pv = -available.y / travel()
                if (sheet.progress + pv * 0.18f < id.my.aurely.shared.playerui.FULL_CLOSE_PROJECTION) {
                    closeNow(pv)
                } else {
                    sheet.settle(1f, pv, lyricsReduce)
                }
                return available
            }
        }
    }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(enabled = lyricsOpen) { lyricsOpen = false }
    BackHandler(enabled = fullLyrics) { exitFull() }

    var touching by remember { mutableStateOf(false) }
    var touchCount by remember { mutableIntStateOf(0) }
    var autoHidden by rememberSaveable { mutableStateOf(false) }
    val keepFullOnTouch = remember { booleanArrayOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(fullLyrics) { if (!fullLyrics) autoHidden = false }
    LaunchedEffect(lyricsOpen, fullLyrics, touching, touchCount) {
        val talkBack = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        if (lyricsOpen && !fullLyrics && !touching && !talkBack) {
            delay(LYRICS_IDLE_MS)
            autoHidden = true
            fullLyrics = true
        }
    }

    SharedTransitionLayout {
    Box(
        modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touching = true
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    if (autoHidden && !keepFullOnTouch[0]) fullLyrics = false
                } finally {
                    keepFullOnTouch[0] = false
                    touching = false
                    touchCount++
                }
            }
        },
    ) {
    val flagship = !lyricsOpen
    AnimatedVisibility(
        flagship,
        enter = fadeIn(tween(MvTheme.motion.ms(if (wantVideoNow) 160 else 400))),
        exit = fadeOut(tween(MvTheme.motion.ms(250))),
    ) {
        val visScope = this
        if (flagshipContent) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = flagshipAlpha(videoReveal.value) }) {
                FlagshipCover(
                    player.title, cover, videoBackdrop, coverTint.value, sheet, canvasUrl, video,
                    trackKey = coverTrackKey,
                    isPlaying = { playerNow.value.isPlaying },
                    dragX = { coverDragPx },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    visibilityScope = visScope,
                )
            }
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) {
                        closeNow(0f)
                        true
                    } else {
                        false
                    }
                }
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to coverTint.value.copy(alpha = 0.56f),
                            0.48f to coverTint.value.copy(alpha = 0.16f),
                            0.78f to Color.Transparent,
                        ),
                        alpha = fullBgAlpha(sheet.progress),
                    )
                }
                .statusBarsPadding(),
    ) {
      Column(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp)
                .fsPadding(fsP, topFrom = 8.dp, topTo = 0.dp, bottomFrom = 20.dp, bottomTo = 16.dp + navBottom),
      ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
        if (video != null) {
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            androidx.compose.animation.AnimatedVisibility(
                visible = videoStage && stageLatched,
                enter = fadeIn(tween(if (MvTheme.motion.reduce) 0 else 300)),
                exit = fadeOut(tween(if (MvTheme.motion.reduce) 0 else 300)),
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = stageReveal(sheet.progress) * videoReveal.value },
            ) {
                VideoBackdrop(tint = coverTint.value, still = videoBackdrop, bleedTop = statusTop + 8.dp, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.fillMaxSize()) {

        val roomStatus = togetherStatus as? id.my.aurely.shared.together.TogetherStatus.InRoom
        androidx.compose.animation.AnimatedVisibility(
            visible = roomStatus != null,
            enter = fadeIn(tween(MvTheme.motion.ms(220))) + androidx.compose.animation.expandVertically(tween(MvTheme.motion.ms(220))),
            exit = fadeOut(tween(MvTheme.motion.ms(160))) + androidx.compose.animation.shrinkVertically(tween(MvTheme.motion.ms(160))),
        ) {
            val shown = remember { androidx.compose.runtime.mutableStateOf(roomStatus) }
            if (roomStatus != null) shown.value = roomStatus
            shown.value?.let { id.my.aurely.app.ui.together.TogetherRoomChip(it, modifier = Modifier.fpItem(sheet, Stage.Header), onClick = onOpenTogether) }
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val motion = MvTheme.motion
            val lyricsScrimActive = remember { androidx.compose.runtime.mutableStateOf(false) }
            val swapMs = if (MvTheme.motion.reduce) 0 else 420
            val swapDensity = androidx.compose.ui.platform.LocalDensity.current
            AnimatedContent(
                targetState = lyricsOpen,
                modifier = Modifier.fillMaxSize().then(if (videoStage || lyricsScrimActive.value) Modifier else Modifier.clipToBounds()),
                transitionSpec = {
                    (if (swapMs == 0) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else if (targetState) {
                        (
                            fadeIn(if (swapMs == 0) snap() else motion.effects()) +
                                scaleIn(spring(dampingRatio = 0.84f, stiffness = 290f), initialScale = 0.94f) +
                                slideInVertically(spring(dampingRatio = 0.84f, stiffness = 290f)) { with(swapDensity) { 28.dp.roundToPx() } }
                        ) togetherWith (
                            fadeOut(motion.effects()) +
                                scaleOut(spring(dampingRatio = 0.96f, stiffness = 340f), targetScale = 0.88f)
                        )
                    } else {
                        fadeIn(tween(swapMs, easing = motion.standard)) togetherWith (
                            fadeOut(tween(240, easing = motion.standard)) +
                                slideOutVertically(tween(swapMs, easing = motion.standard)) { it / 4 }
                        )
                    }).using(SizeTransform(clip = false) { _, _ -> snap() })
                },
                label = "coverLyricsSwap",
            ) { showLyrics ->
                val coverGestures =
                    if (showLyrics) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(guestLocked, queueState, actions) {
                                var dx = 0f
                                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        dx = 0f
                                        tracker.resetTracking()
                                        coverDragJob?.cancel()
                                    },
                                    onDragEnd = {
                                        val limit = size.width / 2f
                                        val speed = tracker.calculateVelocity().x
                                        val fling = 400.dp.toPx()
                                        if (!guestLocked) {
                                            if ((dx < -limit || speed < -fling) && dx < 0f && queueState.hasNext) goNext()
                                            if ((dx > limit || speed > fling) && dx > 0f && queueState.hasPrevious) goPrevious()
                                        }
                                        releaseCover()
                                    },
                                    onDragCancel = { releaseCover() },
                                ) { change, amount ->
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    dx += amount
                                    val can = !guestLocked && (if (dx < 0f) queueState.hasNext else queueState.hasPrevious)
                                    coverDragPx = dx * (if (can) 1f else 0.3f)
                                }
                            }
                    }
                Box(Modifier.fillMaxSize().then(coverGestures)) {
                    if (showLyrics) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalLyricsImmersive provides fullLyrics,
                            LocalLyricsScrimActive provides lyricsScrimActive,
                        ) {
                            lyrics(Modifier.fillMaxSize().nestedScroll(lyricsCloseConn).fpItem(sheet, Stage.Art))
                        }
                    } else if (videoStage) {
                        CoverWithGlow(
                            title = player.title,
                            cover = cover,
                            sheet = sheet,
                            glow = { coverTint.value },
                            video = video,
                            videoStage = videoStage,
                            stageLatched = stageLatched,
                            videoReveal = videoReveal,
                            inPlace = swapInPlace,
                            canvasUrl = canvasUrl,
                            positionMs = { (host.livePositionSeconds() * 1000).toLong() },
                            isPlaying = { playerNow.value.isPlaying },
                        )
                    }
                }
            }
        }

        val motion = MvTheme.motion
        val infoDensity = androidx.compose.ui.platform.LocalDensity.current
        AnimatedContent(
            targetState = fullLyrics && lyricsOpen,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            transitionSpec = {
                val enter =
                    if (motion.reduce) {
                        EnterTransition.None
                    } else {
                        fadeIn(motion.effects()) +
                            slideInVertically(motion.spatial()) { with(infoDensity) { 14.dp.roundToPx() } } +
                            scaleIn(motion.spatial(), initialScale = 0.97f)
                    }
                val exit = if (motion.reduce) ExitTransition.None else fadeOut(motion.effects())
                (enter togetherWith exit).using(
                    SizeTransform(clip = false) { _, _ ->
                        if (motion.reduce) snap() else spring(dampingRatio = 0.96f, stiffness = 340f)
                    },
                )
            },
            label = "fullInfoRow",
        ) contentScope@{ full ->
            if (full) {
                FullInfoRow(player = player, cover = thumbCover, coverModifier = Modifier.coverFlightLayer(sheet), restModifier = Modifier.fpItem(sheet, Stage.Title), onExit = exitFull, onMore = onMore, onMoreTouch = { keepFullOnTouch[0] = true }, onOpenArtist = onOpenArtist)
            } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    lyricsOpen,
                    enter = fadeIn(tween(MvTheme.motion.ms(220))) + expandHorizontally(tween(MvTheme.motion.ms(320))),
                    exit = fadeOut(tween(MvTheme.motion.ms(320))) + shrinkHorizontally(tween(MvTheme.motion.ms(320))),
                ) {
                    Box(Modifier.padding(end = 14.dp)) {
                        MvCoverArt(
                            modifier = Modifier
                                .clickable(role = Role.Button) { lyricsOpen = false }
                                .coverFlightLayer(sheet),
                            size = 48.dp,
                            contentDescription = stringResource(R.string.player_cover, player.title),
                            shape = RoundedCornerShape(8.dp),
                            image = thumbCover,
                        )
                    }
                }
                Column(Modifier.weight(1f).fpItem(sheet, Stage.Title), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MvMarqueeText(
                            text = player.title,
                            style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 22.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
                            active = true,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    PlayerArtistLine(
                        artist = player.artist,
                        style = MvTheme.type.rowTitle.copy(color = Color.White.copy(alpha = 0.72f)),
                        onOpenArtist = onOpenArtist,
                    )
                }
                Row(Modifier.fpItem(sheet, Stage.Title), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.clip(CircleShape).background(c.veil(0.18f))) {
                        MvIconButton(
                            if (liked) PlayerIcons.HeartFilled else MvIcons.Heart,
                            stringResource(if (liked) R.string.player_unlike else R.string.player_like),
                            onToggleLike,
                            tint = mvAnimatedColor(if (liked) c.accent else c.ink).value,
                            boxSize = 52.dp,
                            iconSize = 24.dp,
                            fx = MvIconFx.Pop,
                        )
                    }
                    Box(Modifier.clip(CircleShape).background(c.veil(0.18f))) {
                        MvIconButton(
                            PlayerIcons.MoreVertical,
                            stringResource(R.string.player_more),
                            onMore,
                            tint = c.ink,
                            boxSize = 52.dp,
                            iconSize = 24.dp,
                            fx = MvIconFx.SpreadVertical,
                        )
                    }
                }
            }
            }
        }

        }
        }

        FlagshipSeekBar(
            badge = player.audioFormatBadge?.takeIf { !lyricsOpen },
            onBadgeClick = { sheets.streamInfo() },
            positionMs = player.positionMs,
            durationMs = player.durationMs,
            onSeek = actions.onSeek,
            enabled = !guestLocked,
            modifier =
                Modifier
                    .padding(top = 12.dp)
                    .fpItem(sheet, Stage.Seek)
                    .onGloballyPositioned { gate.seek = it.boundsInWindow() },
        )

        val togetherNotice = rememberTogetherNotice(togetherModel).takeIf { !videoStage }
        val statusHeight by animateDpAsState(
            if (togetherNotice != null) 16.dp else 0.dp,
            if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.96f, stiffness = 500f),
            label = "statusHeight",
        )
        Box(Modifier.fillMaxWidth().height(statusHeight).fpItem(sheet, Stage.Seek), contentAlignment = Alignment.Center) {
            if (togetherNotice != null) TogetherNoticeLine(togetherNotice)
        }

        FlagshipTransport(
            isPlaying = player.isPlaying,
            isLoading = player.isLoading,
            onPrevious = goPrevious,
            onPlayPause = actions.onPlayPause,
            onNext = goNext,
            canGoPrevious = queueState.hasPrevious || player.positionMs > 3_000L,
            canGoNext = queueState.hasNext,
            locked = guestLocked,
            modifier = Modifier.fsCollapse(fsP, gap = 24.dp).padding(bottom = 16.dp).fpItem(sheet, Stage.Controls),
        )

        id.my.aurely.app.ui.together.TogetherToasts(togetherModel)

        AnimatedVisibility(
            !lyricsOpen && lyricsEnabled,
            enter = fadeIn(tween(MvTheme.motion.ms(320))) + expandVertically(tween(MvTheme.motion.ms(320))),
            exit = fadeOut(tween(MvTheme.motion.ms(180))) + shrinkVertically(tween(MvTheme.motion.ms(320))),
        ) {
            val lyricShape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .fsCollapse(fsP)
                    .fillMaxWidth()
                    .fpItem(sheet, Stage.Tools)
                    .clip(lyricShape)
                    .background(c.veil(0.08f))
                    .clickable(role = Role.Button) { lyricsOpen = true }
                    .padding(horizontal = 20.dp)
                    .height(52.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (videoLyric != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MiniLyricStrip(videoLyric, playing = player.isPlaying, fontSize = 17.sp)
                    }
                } else {
                    BasicText(stringResource(R.string.player_no_lyrics_short), style = MvTheme.type.rowTitle.copy(color = Color.White.copy(alpha = 0.55f), fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

      }

        val cardShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(Modifier.fsCollapse(fsP).fillMaxWidth().fpItem(sheet, Stage.Tools)) {
        Column(Modifier.fillMaxWidth().clip(cardShape).background(c.veil(0.08f)).navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvTransportButton(
                icon = PlayerIcons.ListMusic,
                contentDescription = stringResource(R.string.player_open_queue),
                onClick = onOpenQueue,
                size = PlayerControlSize.Dock,
                fx = MvIconFx.Pop,
            )
            val sleepActive = sleepEndsAt != null || queueState.stopAfterTrack
            MvToggleControl(
                icon = PlayerIcons.AlarmClock,
                label = stringResource(R.string.player_sleep_button),
                stateText = if (sleepActive) stringResource(R.string.player_state_on) else stringResource(R.string.player_state_off),
                active = sleepActive,
                onClick = sheets::sleepTimer,
                size = PlayerControlSize.Dock,
                activeColor = c.accent,
                idleColor = c.ink,
                fx = MvIconFx.Wiggle,
            )
            MvTransportButton(
                icon = PlayerIcons.Menu,
                contentDescription = stringResource(R.string.player_more),
                onClick = { sheets.moreControls(onOpenEqualizer, onOpenAmbient) },
                size = PlayerControlSize.Dock,
                fx = MvIconFx.SpreadVertical,
            )
        }
        }
        }
    }
    if (video != null) {
        val pillOn = flagship && !(videoStage && (!swapInPlace || video.frameShown))
        AnimatedVisibility(pillOn, enter = fadeIn(tween(MvTheme.motion.ms(400))), exit = fadeOut(tween(MvTheme.motion.ms(250)))) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.56f)) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.96f).fpItem(sheet, Stage.Art)) { VideoModePill(video, whileLoading = true) }
            }
        }
    }
    }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FlagshipCover(
    title: String,
    cover: (@Composable BoxScope.() -> Unit)?,
    backdrop: (@Composable BoxScope.() -> Unit)?,
    tint: Color,
    sheet: PlayerSheetState,
    canvasUrl: String?,
    video: VideoModeState?,
    trackKey: String,
    isPlaying: () -> Boolean,
    dragX: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
) {
    Box(Modifier.fillMaxSize()) {
        VideoBackdrop(tint = tint, still = backdrop, bleedTop = 0.dp, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fullBackdropAlpha(sheet.progress) })
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(0.56f)) {
            val side = maxOf(maxWidth, maxHeight)
            val fade = Modifier
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val end = 1f - sheet.progress.coerceIn(0f, 1f)
                    drawRect(Brush.verticalGradient(0.72f to Color.Black, 1f to Color.Black.copy(alpha = end)), blendMode = BlendMode.DstIn)
                }
            val shown = backdrop ?: cover
            val openedWith = remember { trackKey }
            val swapImage: (@Composable BoxScope.() -> Unit)? =
                if (shown == null) {
                    null
                } else {
                    {
                        CoverSwap(trackKey, Modifier.fillMaxSize(), dragX = dragX) {
                            shown()
                            if (canvasUrl != null) {
                                MovingCoverLayer(
                                    video = null,
                                    canvasUrl = canvasUrl,
                                    isPlaying = isPlaying,
                                    canvasSettleMs = if (trackKey == openedWith) 0L else CANVAS_SETTLE_MS,
                                )
                            }
                        }
                    }
                }
            Box(Modifier.fillMaxSize().then(fade), contentAlignment = Alignment.Center) {
                MvCoverArt(
                    modifier = Modifier
                        .requiredSize(side)
                        .coverFlightLayer(sheet),
                    contentDescription = stringResource(R.string.player_cover, title),
                    shape = androidx.compose.ui.graphics.RectangleShape,
                    image = swapImage,
                )
            }
            Box(Modifier.fillMaxWidth().height(96.dp).graphicsLayer { alpha = fullBgAlpha(sheet.progress) }.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))))
        }
    }
}

@Composable
private fun FullInfoRow(
    player: ShellPlayerUi,
    cover: (@Composable BoxScope.() -> Unit)?,
    coverModifier: Modifier = Modifier,
    restModifier: Modifier = Modifier,
    onExit: () -> Unit,
    onMore: () -> Unit,
    onMoreTouch: () -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCoverArt(
            modifier = Modifier.clickable(role = Role.Button) { onExit() }.then(coverModifier),
            size = 48.dp,
            contentDescription = stringResource(R.string.player_cover, player.title),
            shape = RoundedCornerShape(8.dp),
            image = cover,
        )
        Column(Modifier.weight(1f).then(restModifier), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MvMarqueeText(
                text = player.title,
                style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 18.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
                active = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PlayerArtistLine(
                artist = player.artist,
                style = MvTheme.type.rowTitle.copy(color = c.accent),
                onOpenArtist = onOpenArtist,
            )
        }
        Box(
            Modifier
                .then(restModifier)
                .clip(CircleShape)
                .background(c.veil(0.18f))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        onMoreTouch()
                    }
                },
        ) {
            MvIconButton(PlayerIcons.MoreVertical, stringResource(R.string.player_more), onMore, tint = c.ink, boxSize = 52.dp, iconSize = 24.dp, fx = MvIconFx.SpreadVertical)
        }
    }
}

private fun Modifier.fsCollapse(
    progress: () -> Float,
    gap: Dp = 0.dp,
): Modifier =
    this
        .graphicsLayer { clip = progress() > 0.001f }
        .layout { measurable, constraints ->
            val f = progress().coerceIn(0f, 1f)
            val gapPx = gap.roundToPx()
            val p = measurable.measure(constraints.copy(minHeight = 0))
            val h = ((p.height + gapPx) * (1f - f)).roundToInt()
            val lift = (8.dp.roundToPx() * f).roundToInt()
            layout(p.width, h) {
                p.placeWithLayer(0, (gapPx * (1f - f)).roundToInt() - lift) { alpha = 1f - f }
            }
        }

private fun Modifier.fsPadding(
    progress: () -> Float,
    topFrom: Dp,
    topTo: Dp,
    bottomFrom: Dp,
    bottomTo: Dp,
): Modifier =
    layout { measurable, constraints ->
        val f = progress().coerceIn(0f, 1f)
        val top = (topFrom.toPx() + (topTo.toPx() - topFrom.toPx()) * f).roundToInt()
        val bottom = (bottomFrom.toPx() + (bottomTo.toPx() - bottomFrom.toPx()) * f).roundToInt()
        val p = measurable.measure(constraints.offset(vertical = -(top + bottom)))
        layout(p.width, p.height + top + bottom) { p.place(0, top) }
    }

private const val LYRICS_IDLE_MS = 3_500L

private const val STAGE_LATCH_AT = 0.72f

private const val SHEET_SETTLED_AT = 0.98f

private fun flagshipAlpha(r: Float): Float {
    val t = ((r - 0.85f) / 0.15f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

private fun stageReveal(p: Float): Float {
    val t = ((p - 0.8f) / 0.2f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun CoverWithGlow(
    title: String,
    cover: (@Composable BoxScope.() -> Unit)?,
    sheet: PlayerSheetState,
    glow: () -> Color,
    video: VideoModeState?,
    videoStage: Boolean,
    stageLatched: Boolean,
    videoReveal: androidx.compose.runtime.State<Float>,
    inPlace: Boolean,
    canvasUrl: String?,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
) {
    val description = stringResource(R.string.player_cover, title)
    var canvasShown by remember(canvasUrl) { mutableStateOf(false) }
    val flightMoving = !(videoStage && stageLatched) && !(canvasUrl != null && !videoStage && canvasShown)
    val flyingCover: (@Composable BoxScope.() -> Unit)? =
        cover?.let { still ->
            val slot: @Composable BoxScope.() -> Unit = {
                androidx.compose.runtime.CompositionLocalProvider(LocalFlightMotion provides flightMoving) { still() }
            }
            slot
        }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .fpItem(sheet, Stage.Art)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(listOf(glow().copy(alpha = 0.28f * (if (inPlace) videoReveal.value else 1f)), Color.Transparent), center, size.minDimension * 0.62f),
                        radius = size.minDimension * 0.62f,
                    )
                },
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MvCoverArt(
                modifier = Modifier
                    .graphicsLayer {
                        val r = videoReveal.value
                        alpha =
                            if (inPlace) {
                                (1f - stageReveal(sheet.progress)) * r
                            } else if (videoStage && !stageLatched) {
                                1f
                            } else {
                                flagshipAlpha(stageReveal(sheet.progress) * r)
                            }
                    }
                    .coverFlightLayer(sheet),
                contentDescription = description,
                shape = RoundedCornerShape(20.dp),
                image = flyingCover,
            )
            if (canvasUrl != null && !videoStage) {
                Box(Modifier.fillMaxHeight().bleedHorizontal(FullPlayerSidePadding).fpItem(sheet, Stage.Art)) {
                    AnimatedCoverStage(canvasUrl, Modifier.fillMaxSize(), isPlaying = isPlaying, onFirstFrame = { canvasShown = true })
                    if (video != null) VideoModePill(video)
                }
            }
            if (video != null) {
                AnimatedVisibility(
                    visible = videoStage && stageLatched,
                    enter = androidx.compose.animation.EnterTransition.None,
                    exit = fadeOut(tween(if (MvTheme.motion.reduce) 0 else 250)),
                    modifier =
                        Modifier.graphicsLayer {
                            val r = videoReveal.value
                            val a = stageReveal(sheet.progress) * r
                            alpha = if (r < 0.999f) maxOf(a, 0.02f) else a
                            val sc = 0.96f + 0.04f * r
                            scaleX = sc
                            scaleY = sc
                        },
                ) {
                    val stageInFront by remember(sheet) { androidx.compose.runtime.derivedStateOf { sheet.progress >= SHEET_SETTLED_AT } }
                    VideoStageFrame(video, positionMs, isPlaying, Modifier.fillMaxSize(), front = stageInFront)
                }
            }
        }
    }
}

private fun Modifier.coverFlightLayer(sheet: PlayerSheetState): Modifier =
    onGloballyPositioned { sheet.fullCover = Rect(it.positionInWindow(), Size(it.size.width.toFloat(), it.size.height.toFloat())).translate(0f, -sheet.layerOffsetY()) }
        .graphicsLayer {
            val p = sheet.progress
            if (p <= SHEET_HANDOFF_AT) {
                alpha = 0f
                return@graphicsLayer
            }
            val mini = sheet.miniCover
            val full = sheet.fullCover
            if (mini == null || full == null || full.width <= 0f || mini.width <= 0f) {
                alpha = coverFadeAlpha(p, hasOrigin = false)
                return@graphicsLayer
            }
            val f =
                coverFlight(
                    p,
                    CoverBox(mini.left, mini.top, mini.width),
                    CoverBox(full.left, full.top, full.width),
                    sheet.layerOffsetY(),
                )
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = f.scale
            scaleY = f.scale
            translationX = f.dx
            translationY = f.dy
        }

private fun Modifier.fpItem(
    sheet: PlayerSheetState,
    index: Int,
): Modifier =
    graphicsLayer {
        val r = fullItemReveal(sheet.progress, index)
        alpha = r.t
        translationY = r.offsetY * density
    }

@Stable
class FullGestureGate {
    var seek: Rect? = null

    fun excludes(windowPosition: Offset): Boolean = seek?.contains(windowPosition) == true
}

@Composable
fun Modifier.fullSheetDragClose(
    sheet: PlayerSheetState,
    density: Float,
    gate: FullGestureGate,
    onHaptic: () -> Unit,
    onClose: (Float) -> Unit,
    onStay: (Float) -> Unit,
): Modifier {
    val origin = remember { arrayOf(Offset.Zero) }
    val closeNow by rememberUpdatedState(onClose)
    val stayNow by rememberUpdatedState(onStay)
    val hapticNow by rememberUpdatedState(onHaptic)
    return this
        .onGloballyPositioned { origin[0] = it.positionInWindow() }
        .pointerInput(density) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val travelDp = (if (sheet.travelPx > 0f) sheet.travelPx else size.height * 0.88f) / density
                val g = FullSheetDrag(travelDp)
                g.down(
                    down.position.x / density,
                    down.position.y / density,
                    down.uptimeMillis,
                    blocked = gate.excludes(origin[0] + down.position),
                    closing = sheet.closing || sheet.held || sheet.isAnimating || sheet.progress < 1f,
                )
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !g.isDragging) return@awaitEachGesture
                        if (change.changedToUpIgnoreConsumed()) {
                            val r = g.up(change.uptimeMillis, cancelled = false)
                            if (r !is FullDragRelease.None) change.consume()
                            when (r) {
                                is FullDragRelease.Close -> closeNow(r.velocity)
                                is FullDragRelease.Stay -> stayNow(r.velocity)
                                FullDragRelease.None -> Unit
                            }
                            break
                        }
                        val f =
                            g.move(
                                change.position.x / density,
                                change.position.y / density,
                                change.uptimeMillis,
                                currentProgress = sheet.progress,
                                contentAtTop = true,
                            )
                        when (f) {
                            is FullDragFrame.Drag -> {
                                change.consume()
                                sheet.dragTo(f.progress)
                                if (f.haptic) hapticNow()
                            }
                            FullDragFrame.Abandon -> return@awaitEachGesture
                            FullDragFrame.None -> Unit
                        }
                    }
                } catch (e: CancellationException) {
                    when (val r = g.up(down.uptimeMillis, cancelled = true)) {
                        is FullDragRelease.Stay -> stayNow(r.velocity)
                        else -> Unit
                    }
                    throw e
                }
            }
        }
}

private fun String.toCoverTint(): Color? = runCatching { Color(0xFF000000.toInt() or removePrefix("#").toInt(16)) }.getOrNull()
