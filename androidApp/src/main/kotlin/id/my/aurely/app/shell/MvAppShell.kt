package id.my.aurely.app.shell

import id.my.aurely.app.designsystem.MvCompactTitle
import id.my.aurely.app.designsystem.mvRecede
import id.my.aurely.app.designsystem.MvRecedeWhile
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.lerp as mvColorLerp
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.derivedStateOf
import id.my.aurely.shared.playerui.SHEET_GHOST_GONE_AT
import id.my.aurely.shared.playerui.SHEET_HANDOFF_AT
import id.my.aurely.shared.playerui.sheetGhostAlpha
import id.my.aurely.shared.playerui.sheetEdgeAlpha
import id.my.aurely.shared.playerui.sheetSurfaceBlend
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.Animatable
import id.my.aurely.shared.playerui.BUBBLE_SIZE
import id.my.aurely.shared.playerui.MINI_ROLL_SETTLE_MS
import id.my.aurely.shared.playerui.DOCK_LIFT_MS
import id.my.aurely.shared.playerui.KEYBOARD_MORPH_WAIT_MS
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import id.my.aurely.app.designsystem.LocalMvBackdrop
import id.my.aurely.app.designsystem.LocalMvPageBackdrop
import id.my.aurely.app.designsystem.rememberMvBackdrop
import id.my.aurely.app.designsystem.MvWebHost
import id.my.aurely.app.designsystem.mvBackdropSource
import android.content.Context
import id.my.aurely.app.designsystem.MvSlideUp
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.delay
import id.my.aurely.shared.playerui.SCROLL_NEAR_TOP_DP
import id.my.aurely.shared.playerui.nextPageOffset
import id.my.aurely.shared.playerui.scrollDiscNext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import id.my.aurely.app.ui.player.FullGestureGate
import id.my.aurely.app.ui.player.MiniLyric
import id.my.aurely.app.ui.player.MvMiniDock
import id.my.aurely.app.ui.player.PlayerSheetState
import id.my.aurely.app.ui.player.fullSheetDragClose
import id.my.aurely.app.ui.player.rememberPlayerSheetState
import id.my.aurely.shared.playerui.MiniMode
import id.my.aurely.shared.playerui.MiniSide
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import id.my.aurely.shared.playerui.MorphBox
import id.my.aurely.shared.playerui.MorphRadii
import id.my.aurely.shared.playerui.SheetMorph
import id.my.aurely.shared.playerui.sheetBgAlpha
import id.my.aurely.shared.playerui.sheetMorph
import id.my.aurely.shared.playerui.fullSheetRadius
import id.my.aurely.shared.playerui.sheetOffsetY
import kotlinx.coroutines.launch
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.mvGlow
import id.my.aurely.shared.designsystem.ResolvedMode
import id.my.aurely.app.designsystem.MvSheetSurface
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.ui.player.MvMiniBubble
import id.my.aurely.app.ui.player.MvMiniPlayer
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.MiniPlayerPresentation
import id.my.aurely.shared.navigation.Overlay
import id.my.aurely.shared.navigation.ShellLayout
import id.my.aurely.shared.navigation.ShellMetrics
import id.my.aurely.shared.navigation.miniPlayerPresentation
import id.my.aurely.shared.navigation.shellLayoutFor
import id.my.aurely.shared.navigation.visibleTabs

@Composable
fun MvAppShell(
    nav: MvNavController,
    player: ShellPlayerUi?,
    playerActions: ShellPlayerActions,
    fullPlayer: @Composable (close: (velocity: Float) -> Unit, sheet: PlayerSheetState, gate: FullGestureGate) -> Unit,
    queue: @Composable (onClose: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    miniMode: MiniMode = MiniMode(),
    onMiniCollapsedChange: (Boolean) -> Unit = {},
    onMiniSideChange: (MiniSide) -> Unit = {},
    sheet: PlayerSheetState = rememberPlayerSheetState(),
    lyricLine: () -> MiniLyric? = { null },
    miniCover: (@Composable BoxScope.() -> Unit)? = null,
    userPlayTick: Int = 0,
    sidebarPlaylists: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable (route: AppRoute, contentPadding: PaddingValues) -> Unit,
) {
    val hasTrack = player != null
    @Suppress("NAME_SHADOWING")
    val player = if (MvChromeVisibility.miniPlayerHidden) null else player
    val colors = MvTheme.colors
    val state = nav.state
    SystemBarsEffect(isDark = colors.isDark)
    BackHandler(enabled = state.canGoBack) { nav.back() }

    val themeSettings = MvTheme.settings
    val glow: Modifier =
        if (themeSettings.glow) {
            Modifier.mvGlow(themeSettings.glowLevel.alpha(if (colors.isDark) ResolvedMode.Dark else ResolvedMode.Light))
        } else {
            Modifier
        }
    val backdrop = rememberMvBackdrop()
    val pageProbe = remember { PageScrollProbe() }
    CompositionLocalProvider(LocalMvBackdrop provides backdrop, LocalMvPageBackdrop provides backdrop, LocalPageScrollProbe provides pageProbe) {
    BoxWithConstraints(modifier.fillMaxSize().background(colors.bg)) {
        val density = LocalDensity.current
        val layout = shellLayoutFor(maxWidth.value * MvTheme.settings.textScale.factor)
        val imeInsets = WindowInsets.ime
        val imeOpen = imeInsets.getBottom(density) > 0
        val navInset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val settingsMode = layout == ShellLayout.BottomBar && (state.top is AppRoute.Settings || MvChromeVisibility.settingsLike)
        var discLock by remember { mutableStateOf(settingsMode) }
        val basePresentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, lockedDisc = discLock)

        var scrollDisc by remember { mutableStateOf(false) }
        var pageOffsetPx by remember { mutableFloatStateOf(0f) }
        val nearTopPx = with(density) { SCROLL_NEAR_TOP_DP.dp.toPx() }
        val scrollWatcher =
            remember(nearTopPx) {
                object : NestedScrollConnection {
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (consumed.y != 0f || available.y != 0f) {
                            pageOffsetPx = nextPageOffset(pageOffsetPx, consumed.y, available.y)
                            scrollDisc = scrollDiscNext(scrollDisc, pageOffsetPx, nearTopPx, moved = consumed.y != 0f)
                        }
                        return Offset.Zero
                    }
                }
            }
        LaunchedEffect(userPlayTick) {
            if (userPlayTick > 0) scrollDisc = false
        }
        LaunchedEffect(state.top, nav.reselectTick) {
            pageOffsetPx = 0f
            scrollDisc = false
        }
        LaunchedEffect(pageProbe.topTick) {
            if (pageProbe.topTick > 0) {
                pageOffsetPx = minOf(pageOffsetPx, nearTopPx)
                scrollDisc = false
            }
        }
        val unlockedPresentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, scrollDisc)
        val presentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, scrollDisc, lockedDisc = discLock)

        val dockDrop = remember { Animatable(if (settingsMode) 1f else 0f) }
        var wasDiscBeforeSettings by remember { mutableStateOf(false) }
        val reduceMotionForDock = MvTheme.motion.reduce
        val dockDownSpec = tween<Float>(MvTheme.motion.ms(340), easing = MvTheme.motion.sheet)
        val dockUpSpec = tween<Float>(MvTheme.motion.ms(280), easing = MvTheme.motion.sheet)
        LaunchedEffect(settingsMode) {
            if (settingsMode) {
                wasDiscBeforeSettings = unlockedPresentation == MiniPlayerPresentation.Bubble
                discLock = true
                if (!reduceMotionForDock && unlockedPresentation == MiniPlayerPresentation.Card) delay(MINI_ROLL_SETTLE_MS + 40L)
                if (reduceMotionForDock) {
                    dockDrop.snapTo(1f)
                } else {
                    dockDrop.animateTo(1f, dockDownSpec)
                }
            } else {
                if (reduceMotionForDock) {
                    dockDrop.snapTo(0f)
                } else {
                    dockDrop.animateTo(0f, dockUpSpec)
                }
                if (!wasDiscBeforeSettings && miniMode.side != MiniSide.Right) onMiniSideChange(MiniSide.Right)
                scrollDisc = false
                pageOffsetPx = 0f
                discLock = false
            }
        }

        val reduceMotion = MvTheme.motion.reduce
        val discBeforeIme = miniPlayerPresentation(layout, player != null, false, miniMode.collapsed, scrollDisc) == MiniPlayerPresentation.Bubble
        val followKeyboardNow = discBeforeIme || reduceMotion
        var dockReleased by remember { mutableStateOf(false) }
        LaunchedEffect(imeOpen, followKeyboardNow) {
            if (!imeOpen) {
                dockReleased = false
            } else if (followKeyboardNow) {
                dockReleased = true
            } else {
                delay(KEYBOARD_MORPH_WAIT_MS)
                dockReleased = true
            }
        }
        val dockLift =
            animateFloatAsState(
                targetValue = if (dockReleased) 1f else 0f,
                animationSpec = if (followKeyboardNow) snap() else tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard),
                label = "dockLift",
            )
        val gutter = ShellMetrics.contentGutterDp(layout).dp
        val navHideTarget = if (layout == ShellLayout.BottomBar && MvChromeVisibility.navHidden) 1f else 0f
        val navHideState =
            animateFloatAsState(
                targetValue = navHideTarget,
                animationSpec = if (MvTheme.motion.reduce) snap() else tween(MvTheme.motion.ms(320), easing = MvTheme.motion.sheet),
                label = "navHide",
            )
        val normalBottom = ShellMetrics.contentBottomPaddingDp(layout, basePresentation, imeOpen, navInset.value)
        val pagePadding =
            PaddingValues(
                start = gutter,
                end = gutter,
                top = if (layout != ShellLayout.BottomBar) ShellMetrics.WIDE_TOP_PADDING_DP.dp else 0.dp,
                bottom = (if (navHideTarget == 1f) navInset.value else normalBottom).dp,
            )
        val tabs = remember(nav.features) { visibleTabs(nav.features) }
        val openPlayer = { nav.openOverlay(Overlay.FullPlayer) }

        val backdropRecording: () -> Boolean = remember(sheet) { { !(sheet.progress >= 0.999f && !sheet.held) } }
        val miniCanvasActive by remember(sheet) { androidx.compose.runtime.derivedStateOf { sheet.progress <= 0.001f && !sheet.held } }
        androidx.compose.runtime.CompositionLocalProvider(id.my.aurely.app.ui.player.LocalMiniCanvasActive provides miniCanvasActive) {
        Box(Modifier.fillMaxSize().mvRecede()) {
        when (layout) {
            ShellLayout.BottomBar -> {
                CompositionLocalProvider(LocalMvBackdrop provides null) {
                Column(Modifier.fillMaxSize().mvBackdropSource(backdrop, active = backdropRecording)) {
                    PageArea(
                        state.top,
                        state.stack.size,
                        pagePadding,
                        content,
                        Modifier
                            .weight(1f)
                            .nestedScroll(scrollWatcher),
                        pageModifier = { route ->
                            if (route == AppRoute.Home || MvChromeVisibility.headerHidden) {
                                Modifier
                            } else {
                                Modifier
                                    .statusBarsPadding()
                                    .padding(top = PAGE_TOP_GAP_DP.dp)
                                    .clipToBounds()
                                    .then(if (MvWebHost.active) Modifier else Modifier.mvTopEdgeFade(fadeHeight = TOP_FADE_DP.dp, color = colors.bg, scrolledPx = { pageOffsetPx }))
                            }
                        },
                    )
                }
                }
                val compactAfterPx = with(density) { 56.dp.toPx() }
                val titleScrolled by remember(compactAfterPx) { androidx.compose.runtime.derivedStateOf { pageOffsetPx > compactAfterPx } }
                MvCompactTitle(
                    title =
                        when (val r = state.top) {
                            AppRoute.Library -> stringResource(R.string.nav_library)
                            AppRoute.Downloads -> stringResource(R.string.nav_downloads)
                            is AppRoute.Settings -> if (r.section == null) stringResource(R.string.nav_settings) else null
                            else -> null
                        },
                    scrolled = titleScrolled,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                Box(Modifier.fillMaxSize().then(glow))
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .offset {
                                val ime = imeInsets.getBottom(this).toFloat()
                                val f = if (followKeyboardNow) 1f else dockLift.value
                                IntOffset(0, -(ime * f).toInt())
                            }
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(start = 12.dp, end = 12.dp, bottom = if (imeOpen) (if (player != null) 0.dp else 8.dp) else maxOf(12.dp, navInset)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val connState = rememberConnectionState(loading = player?.isLoading == true)
                    val bannerSlot = remember { BannerSlotState() }
                    if (player != null) {
                        val dockDropPx = with(density) { (64f + 8f + (BUBBLE_SIZE - 64f) / 2f).dp.toPx() }
                        MvMiniDock(
                            presentation = presentation,
                            player = player,
                            actions = playerActions,
                            side = if (discLock) MiniSide.Right else miniMode.side,
                            lockedDisc = discLock,
                            modifier =
                                Modifier
                                    .padding(bottom = 8.dp)
                                    .graphicsLayer {
                                        translationY =
                                            (if (imeOpen) 0f else dockDrop.value * (dockDropPx + bannerSlot.visualPx())) +
                                                bannerSlot.compensationPx()
                                    },
                            sheet = sheet,
                            onOpenPlayer = openPlayer,
                            onExpand = {
                                scrollDisc = false
                                onMiniCollapsedChange(false)
                            },
                            onCollapse = { side ->
                                onMiniSideChange(side)
                                onMiniCollapsedChange(true)
                            },
                            onSideChange = onMiniSideChange,
                            cardMaxWidth = 448.dp,
                            lyricLine = lyricLine,
                            cover = miniCover,
                        )
                    }
                    MvConnectionBannerSlot(connState, bannerSlot)
                    MvSlideUp(
                        visible = !imeOpen,
                        modifier =
                            Modifier.graphicsLayer {
                                val p = maxOf(sheet.progress.coerceIn(0f, 1f), navHideState.value)
                                if (p > 0f) {
                                    translationY = p * (size.height + maxOf(12.dp, navInset).toPx() + 16.dp.toPx())
                                    alpha = 1f - 0.6f * p
                                }
                            },
                    ) {
                        MvBottomNav(
                            tabs = tabs,
                            selected = state.selectedTab,
                            onSelect = nav::selectTab,
                            collapsed = settingsMode,
                            iconsOnly = MvChromeVisibility.navIconsOnly,
                        )
                    }
                }
            }
            ShellLayout.Sidebar, ShellLayout.Rail -> {
                Box(Modifier.fillMaxSize().then(glow))
                Row(Modifier.fillMaxSize()) {
                    if (layout == ShellLayout.Rail) {
                        MvNavRail(
                            tabs = tabs,
                            top = state.top,
                            selectedTab = state.selectedTab,
                            onSelectTab = nav::selectTab,
                            onNavigate = nav::navigate,
                            showSettings = nav.features.settings,
                        )
                    } else {
                        MvSidebar(
                            tabs = tabs,
                            top = state.top,
                            selectedTab = state.selectedTab,
                            onSelectTab = nav::selectTab,
                            onNavigate = nav::navigate,
                            showSettings = nav.features.settings,
                            playlists = sidebarPlaylists,
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        CompositionLocalProvider(LocalMvBackdrop provides null) {
                            PageArea(
                                route = state.top,
                                depth = state.stack.size,
                                padding = pagePadding,
                                content = content,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).mvBackdropSource(backdrop, active = backdropRecording),
                            )
                        }
                        if (player != null) {
                            MvMiniDock(
                                presentation = presentation,
                                player = player,
                                actions = playerActions,
                                side = miniMode.side,
                                sheet = sheet,
                                onOpenPlayer = openPlayer,
                                onExpand = { onMiniCollapsedChange(false) },
                                onCollapse = { side ->
                                    onMiniSideChange(side)
                                    onMiniCollapsedChange(true)
                                },
                                onSideChange = onMiniSideChange,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                        .padding(horizontal = gutter, vertical = 16.dp),
                                cardMaxWidth = ShellMetrics.CONTENT_MAX_WIDTH_DP.dp,
                                lyricLine = lyricLine,
                                cover = miniCover,
                            )
                        }
                    }
                }
            }
        }
        }
        }

        FullPlayerLayer(
            open = Overlay.FullPlayer in state.overlays,
            topIsFull = state.overlays.lastOrNull() == Overlay.FullPlayer,
            hasPlayer = hasTrack,
            sheet = sheet,
            fallbackTravelPx = with(density) { maxHeight.toPx() } * 0.88f,
            onClosed = { nav.closeOverlay(Overlay.FullPlayer) },
            content = fullPlayer,
        )

        state.overlays.forEach { overlay ->
            key(overlay) {
                val close = { nav.closeOverlay(overlay) }
                when (overlay) {
                    Overlay.FullPlayer -> Unit
                    Overlay.Queue ->
                        if (layout == ShellLayout.Sidebar) {
                            BackHandler { close() }
                            QueuePanel(content = { queue(close) })
                        } else {
                            QueueSheet(
                                maxSheetHeight = maxHeight * 0.85f,
                                bottomInset = maxOf(12.dp, navInset),
                                onDismiss = close,
                                content = { animatedClose -> queue(animatedClose) },
                            )
                        }
                }
            }
        }
    }
    }
}

private const val PAGE_TOP_GAP_DP = 8

private const val TOP_FADE_DP = 20

private fun Modifier.mvTopEdgeFade(fadeHeight: Dp, color: Color, scrolledPx: () -> Float): Modifier =
    this.drawWithCache {
        val fullPx = fadeHeight.toPx()
        val fullBrush = Brush.verticalGradient(0f to color, 1f to Color.Transparent, startY = 0f, endY = fullPx)
        onDrawWithContent {
            drawContent()
            val h = minOf(fullPx, scrolledPx())
            if (h > 0.5f) {
                val brush =
                    if (h >= fullPx) fullBrush else Brush.verticalGradient(0f to color, 1f to Color.Transparent, startY = 0f, endY = h)
                drawRect(brush = brush, size = androidx.compose.ui.geometry.Size(size.width, h))
            }
        }
    }

@Composable
private fun FullPlayerLayer(
    open: Boolean,
    topIsFull: Boolean,
    hasPlayer: Boolean,
    sheet: PlayerSheetState,
    fallbackTravelPx: Float,
    onClosed: () -> Unit,
    content: @Composable (close: (Float) -> Unit, sheet: PlayerSheetState, gate: FullGestureGate) -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val gate = remember { FullGestureGate() }
    val onClosedNow by rememberUpdatedState(onClosed)
    sheet.fallbackTravelPx = fallbackTravelPx

    val close: (Float) -> Unit = { velocity ->
        if (!sheet.closing) {
            sheet.closing = true
            scope.launch {
                try {
                    sheet.settle(0f, velocity, reduce)
                } finally {
                    onClosedNow()
                    sheet.closing = false
                    sheet.jumpTo(0f)
                }
            }
        }
    }

    LaunchedEffect(open) {
        if (open && !sheet.held && !sheet.closing && sheet.progress < 1f) sheet.settle(1f, 0f, reduce)
    }
    LaunchedEffect(open, sheet.held) {
        if (!sheet.held) return@LaunchedEffect
        var idleTicks = 0
        while (sheet.held) {
            delay(120)
            idleTicks = if (sheet.isIdle && !sheet.closing) idleTicks + 1 else 0
            if (idleTicks >= 4) {
                if (open) {
                    sheet.settle(1f, 0f, reduce)
                } else {
                    sheet.settle(0f, 0f, reduce)
                    sheet.jumpTo(0f)
                }
                sheet.held = false
            }
        }
    }
    LaunchedEffect(hasPlayer) {
        if (!hasPlayer && open) {
            sheet.jumpTo(0f)
            onClosedNow()
        }
    }
    if (!(open || sheet.held) || !hasPlayer) return
    BackHandler(enabled = open && topIsFull && !sheet.closing) { close(0f) }
    run {
        val bgColor = MvTheme.colors.bg
        val cardColor = MvTheme.colors.raised.compositeOver(bgColor)
        val edgeColor = MvTheme.colors.ink.copy(alpha = 0.16f)
        val accent = MvTheme.colors.accent
        Box(
            Modifier
                .fillMaxSize()
                .mvRecede()
                .blockPointerInput()
                .fullSheetDragClose(
                    sheet = sheet,
                    density = density,
                    gate = gate,
                    onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    onClose = close,
                    onStay = { v -> scope.launch { sheet.settle(1f, v, reduce) } },
                ),
        ) {
            val origin = remember { floatArrayOf(0f, 0f) }
            val morphShapes = remember { SheetMorphShapeCache() }
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned {
                        val o = it.positionInWindow()
                        origin[0] = o.x
                        origin[1] = o.y
                    }
                    .graphicsLayer {
                        val travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx
                        val moving = sheet.progress < 1f
                        shape =
                            if (moving) {
                                morphShapes.shape(
                                    progress = sheet.progress,
                                    mini = sheet.miniCard,
                                    originX = origin[0],
                                    originY = origin[1],
                                    width = size.width,
                                    height = size.height,
                                    travel = travel,
                                    density = density,
                                    cornerDp = sheet.miniCornerDp,
                                )
                            } else {
                                androidx.compose.ui.graphics.RectangleShape
                            }
                        clip = moving
                    }
                    .drawBehind {
                        val hasCard = sheet.miniCard != null
                        val fillNow = sheet.miniFill
                        val card = if (fillNow != null) fillNow.compositeOver(bgColor) else cardColor
                        val color = if (hasCard) mvColorLerp(card, bgColor, sheetSurfaceBlend(sheet.progress)) else bgColor
                        val bgAlpha =
                            if (hasCard) {
                                if (sheet.progress > SHEET_HANDOFF_AT) 1f else 0f
                            } else {
                                sheetBgAlpha(sheet.progress, false)
                            }
                        drawRect(color, alpha = bgAlpha)
                        val mini = sheet.miniCard
                        val veil = 1f - sheetSurfaceBlend(sheet.progress)
                        if (hasCard && mini != null && bgAlpha > 0f && veil > 0f) {
                            drawRect(
                                Brush.linearGradient(
                                    colors =
                                        if (fillNow != null) {
                                            listOf(Color.White.copy(alpha = 0.10f * veil), Color.Transparent, Color.Black.copy(alpha = 0.12f * veil))
                                        } else {
                                            listOf(accent.copy(alpha = 0.10f * veil), Color.Transparent, accent.copy(alpha = 0.14f * veil))
                                        },
                                    start = Offset(mini.left - origin[0], mini.top - origin[1]),
                                    end = Offset(mini.right - origin[0], mini.bottom - origin[1]),
                                ),
                            )
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val mini = sheet.miniCard ?: return@drawWithContent
                        if (sheet.progress <= SHEET_HANDOFF_AT) return@drawWithContent
                        val alpha = sheetEdgeAlpha(sheet.progress)
                        if (alpha <= 0f) return@drawWithContent
                        val outline =
                            morphShapes.shape(
                                progress = sheet.progress,
                                mini = mini,
                                originX = origin[0],
                                originY = origin[1],
                                width = size.width,
                                height = size.height,
                                travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx,
                                density = this.density,
                                cornerDp = sheet.miniCornerDp,
                            ).createOutline(size, layoutDirection, this)
                        val edgeStart = if (sheet.miniFill != null) Color.White.copy(alpha = 0.16f) else accent.copy(alpha = 0.25f)
                        val edge = mvColorLerp(edgeStart, edgeColor, sheetSurfaceBlend(sheet.progress))
                        drawOutline(outline, edge, alpha = alpha, style = Stroke(2.dp.toPx()))
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx
                            translationY = sheetOffsetY(sheet.progress, travel)
                        },
                ) {
                    content(close, sheet, gate)
                }
                MiniGhostLayer(sheet, origin)
            }
        }
    }
}

@Composable
private fun MiniGhostLayer(
    sheet: PlayerSheetState,
    origin: FloatArray,
) {
    val visible by remember(sheet) { derivedStateOf { sheet.progress < SHEET_GHOST_GONE_AT } }
    val ghost = sheet.miniGhost
    if (!visible || ghost == null || sheet.miniCard == null) return
    Box(
        Modifier
            .layout { measurable, constraints ->
                val width = sheet.miniCard?.width?.roundToInt() ?: constraints.maxWidth
                val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val mini = sheet.miniCard
                if (mini == null) {
                    alpha = 0f
                } else {
                    translationX = mini.left - origin[0]
                    translationY = (mini.top - origin[1]) * (1f - sheet.progress)
                    alpha = if (sheet.progress > SHEET_HANDOFF_AT) sheetGhostAlpha(sheet.progress) else 0f
                }
            }
            .clearAndSetSemantics { },
    ) {
        ghost()
    }
}

private class SheetMorphShape(private val m: SheetMorph) : Shape {
    private var cachedDirection: LayoutDirection? = null
    private var cachedOutline: Outline? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val cached = cachedOutline
        if (cached != null && cachedDirection == layoutDirection) return cached
        return buildOutline(layoutDirection).also {
            cachedOutline = it
            cachedDirection = layoutDirection
        }
    }

    private fun buildOutline(layoutDirection: LayoutDirection): Outline {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val rs = if (rtl) m.radii.topEnd else m.radii.topStart
        val re = if (rtl) m.radii.topStart else m.radii.topEnd
        val bs = if (rtl) m.radii.bottomEnd else m.radii.bottomStart
        val be = if (rtl) m.radii.bottomStart else m.radii.bottomEnd
        return Outline.Rounded(
            RoundRect(
                left = m.box.left,
                top = m.box.top,
                right = m.box.right,
                bottom = m.box.bottom,
                topLeftCornerRadius = CornerRadius(rs),
                topRightCornerRadius = CornerRadius(re),
                bottomRightCornerRadius = CornerRadius(be),
                bottomLeftCornerRadius = CornerRadius(bs),
            ),
        )
    }
}

private class SheetMorphShapeCache {
    private var progress = Float.NaN
    private var mini: androidx.compose.ui.geometry.Rect? = null
    private var originX = Float.NaN
    private var originY = Float.NaN
    private var width = Float.NaN
    private var height = Float.NaN
    private var travel = Float.NaN
    private var density = Float.NaN
    private var cornerDp: Float? = null
    private var shape: Shape? = null

    fun shape(
        progress: Float,
        mini: androidx.compose.ui.geometry.Rect?,
        originX: Float,
        originY: Float,
        width: Float,
        height: Float,
        travel: Float,
        density: Float,
        cornerDp: Float? = null,
    ): Shape {
        val cached = shape
        if (cached != null &&
            this.progress == progress && this.mini == mini &&
            this.originX == originX && this.originY == originY &&
            this.width == width && this.height == height &&
            this.travel == travel && this.density == density && this.cornerDp == cornerDp
        ) {
            return cached
        }
        val m =
            sheetMorph(
                p = progress,
                mini = mini?.let { MorphBox(it.left - originX, it.top - originY, it.right - originX, it.bottom - originY) },
                miniRadii =
                    cornerDp?.let { MorphRadii(it * density, it * density, it * density, it * density) }
                        ?: MorphRadii(30.4f * density, 14.4f * density, 30.4f * density, 14.4f * density),
                width = width,
                height = height,
                travel = travel,
                density = density,
            )
        this.progress = progress
        this.mini = mini
        this.originX = originX
        this.originY = originY
        this.width = width
        this.height = height
        this.travel = travel
        this.density = density
        this.cornerDp = cornerDp
        return SheetMorphShape(m).also { shape = it }
    }
}

@Composable
private fun PageArea(
    route: AppRoute,
    depth: Int,
    padding: PaddingValues,
    content: @Composable (AppRoute, PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
    pageModifier: @Composable (AppRoute) -> Modifier = { Modifier },
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ShellMetrics.CONTENT_MAX_WIDTH_DP.dp).fillMaxSize()) {
            PageTransition(route = route, depth = depth, padding = padding, content = content, modifier = Modifier.fillMaxSize(), pageModifier = pageModifier)
        }
    }
}

@Composable
private fun BoxScope.QueuePanel(content: @Composable () -> Unit) {
    val c = MvTheme.colors
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .width(ShellMetrics.QUEUE_PANEL_WIDTH_DP.dp)
            .fillMaxHeight()
            .background(c.card)
            .drawBehind { drawLine(c.line, Offset(0.5f, 0f), Offset(0.5f, size.height), 1.dp.toPx()) }
            .windowInsetsPadding(
                WindowInsets.systemBars.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End,
                ),
            )
            .blockPointerInput(),
    ) { content() }
}

@Composable
private fun BoxScope.QueueSheet(
    maxSheetHeight: Dp,
    bottomInset: Dp,
    onDismiss: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    MvRecedeWhile(true)
    val label = stringResource(R.string.action_close)
    val motion = MvTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentDismiss by rememberUpdatedState(onDismiss)
    var sheetHeight by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(with(density) { maxSheetHeight.toPx() }) }
    var closing by remember { mutableStateOf(false) }
    val travel = if (sheetHeight > 0f) sheetHeight else with(density) { maxSheetHeight.toPx() }

    LaunchedEffect(Unit) {
        animate(dragY, 0f, 0f, id.my.aurely.app.designsystem.MochyMotion.sheet()) { v, _ ->
            dragY = v
        }
    }

    val requestClose: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                animate(dragY, travel, 0f, tween(motion.ms(220), easing = motion.standard)) { v, _ -> dragY = v }
                currentDismiss()
            }
        }
    }
    BackHandler(enabled = !closing) { requestClose() }

    suspend fun settle(velocityY: Float) {
        if (dragY > travel * 0.3f || velocityY > 1500f) {
            closing = true
            animate(dragY, travel, velocityY.coerceAtLeast(0f), tween(motion.ms(180), easing = motion.standard)) { v, _ -> dragY = v }
            currentDismiss()
        } else {
            animate(dragY, 0f, 0f, spring(dampingRatio = 0.92f, stiffness = Spring.StiffnessMedium)) { v, _ -> dragY = v }
        }
    }

    val connection =
        remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y < 0f && dragY > 0f) {
                        val target = (dragY + available.y).coerceAtLeast(0f)
                        val used = target - dragY
                        dragY = target
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y > 0f && source == NestedScrollSource.Drag) {
                        dragY += available.y
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragY > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f * (1f - (dragY / travel).coerceIn(0f, 1f))))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                role = Role.Button,
                onClick = requestClose,
            ),
    )
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = 448.dp)
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .onSizeChanged { sheetHeight = it.height.toFloat() }
            .blockPointerInput()
            .nestedScroll(connection)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                onDragStopped = { velocity -> settle(velocity) },
            )
            .graphicsLayer { translationY = dragY },
    ) {
        MvSheetSurface(bottomPadding = bottomInset) { content(requestClose) }
    }
}

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) { detectTapGestures { } }

@Composable
private fun SystemBarsEffect(isDark: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity, isDark) {
        val transparent = android.graphics.Color.TRANSPARENT
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark },
            navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark },
        )
        onDispose { }
    }
}

private tailrec fun Context.findActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
