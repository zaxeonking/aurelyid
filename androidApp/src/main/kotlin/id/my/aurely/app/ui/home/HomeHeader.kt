package id.my.aurely.app.ui.home

import androidx.compose.foundation.layout.statusBars
import id.my.aurely.app.designsystem.mvPressScale
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import id.my.aurely.app.R
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.lerp
import id.my.aurely.app.designsystem.Bloub
import id.my.aurely.app.designsystem.BloubMood
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvSlidersButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.mvClickable
import id.my.aurely.app.designsystem.mvFocusRing
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.NavFeatures
import id.my.aurely.shared.navigation.SearchView
import id.my.aurely.shared.navigation.SettingsSection

enum class HomeHeaderPart { All, Top, Search }

@Composable
fun HomeHeader(
    greeting: String,
    features: NavFeatures,
    currentRoute: AppRoute,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    timerActive: Boolean = false,
    onSleepTimer: (() -> Unit)? = null,
    onTutorial: (() -> Unit)? = null,
    part: HomeHeaderPart = HomeHeaderPart.All,
    stuck: Boolean = false,
    profile: id.my.aurely.app.ui.image.AccountProfileUi? = null,
) {
    val c = MvTheme.colors
    var drawer by remember { mutableStateOf(false) }
    var drawerPhotoShown by remember { mutableStateOf(false) }
    var avatarRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val stuckTop by animateDpAsState(if (stuck) 12.dp else 16.dp, if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.92f, stiffness = 420f), label = "searchTop")
    val stuckBottom by animateDpAsState(if (stuck) 8.dp else 0.dp, if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.92f, stiffness = 420f), label = "searchBottom")
    val columnModifier =
        if (part == HomeHeaderPart.Search) {
            Modifier.fillMaxWidth().then(modifier).padding(top = stuckTop.coerceAtLeast(0.dp), bottom = stuckBottom.coerceAtLeast(0.dp))
        } else {
            modifier.fillMaxWidth()
        }
    Column(columnModifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (part != HomeHeaderPart.Search) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
            val avatarSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(maxOf(44.dp, MvTheme.dims.touch))
                    .graphicsLayer { alpha = if (drawer && drawerPhotoShown) 0f else 1f }
                    .onGloballyPositioned { avatarRect = androidx.compose.ui.geometry.Rect(it.positionOnScreen(), it.size.toSize()) }
                    .mvPressScale(avatarSource, pressedScale = 0.92f)
                    .clip(MvTheme.shapes.control)
                    .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                    .border(1.dp, c.veil(0.10f), MvTheme.shapes.control)
                    .mvFocusRing(avatarSource, MvTheme.shapes.control)
                    .mvClickable(avatarSource, true) { drawer = true },
                contentAlignment = Alignment.Center,
            ) {
                if (profile != null) {
                    id.my.aurely.app.ui.image.ProfileAvatar(
                        photoUrl = profile.photoUrl,
                        name = profile.name,
                        size = maxOf(44.dp, MvTheme.dims.touch),
                        description = stringResource(R.string.home_open_menu),
                        localUri = profile.localAvatar,
                        shape = MvTheme.shapes.control,
                    )
                } else {
                    MvIcon(HomeIcons.UserRound, stringResource(R.string.home_open_menu), size = MvTheme.dims.iconLarge)
                }
            }
            }
            Column(Modifier.weight(1f)) {
                val greetingStyle = MvTheme.type.caption.copy(fontSize = 12.5.sp, color = c.inkMuted)
                if (profile != null && !profile.loading) {
                    val texts = remember(greeting, profile.name) { listOf(greeting, profile.name) }
                    AlternatingTypeText(texts, greetingStyle)
                } else {
                    BasicText(greeting, style = greetingStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        stringResource(R.string.app_name),
                        style = MvTheme.type.sectionTitle.copy(fontSize = 22.4.sp, lineHeight = 1.em, color = c.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            Box(
                Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Bloub(
                    BloubMood.Idle,
                    size = 36.dp,
                    eye = c.bg,
                    playful = true,
                    contentDescription = stringResource(R.string.app_name),
                )
            }
            Box {
                MvIconButton(
                    icon = HomeIcons.Bell,
                    contentDescription = stringResource(R.string.home_notifications),
                    onClick = {
                        id.my.aurely.app.notify.NotificationInbox.request.value = ""
                    },
                    tint = c.ink,
                )
            }

        }
    }
    if (drawer) {
        HomeMenuDrawer(features = features, current = currentRoute, anchor = avatarRect, onNavigate = onNavigate, onTutorial = onTutorial, onPhotoShown = { drawerPhotoShown = it }, onClose = { drawer = false; drawerPhotoShown = false })
    }
}

private data class DrawerItem(val route: AppRoute, val icon: ImageVector, val label: Int, val needsDownloads: Boolean = false, val needsSettings: Boolean = false, val section: Int? = null)

private val DrawerItems =
    listOf(
        DrawerItem(AppRoute.Browse, ShellIcons.ListMusic, R.string.nav_browse, section = R.string.drawer_section_main),
        DrawerItem(AppRoute.Podcasts, HomeIcons.Mic, R.string.nav_podcasts),
        DrawerItem(AppRoute.History, ShellIcons.History, R.string.nav_history),
        DrawerItem(AppRoute.Recap, ShellIcons.Chart, R.string.nav_recap),
        DrawerItem(AppRoute.Settings(SettingsSection.Equalizer), HomeIcons.AudioLines, R.string.drawer_equalizer, needsSettings = true, section = R.string.drawer_section_more),
        DrawerItem(AppRoute.Settings(SettingsSection.Theme), ShellIcons.Palette, R.string.nav_theme, needsSettings = true),
        DrawerItem(AppRoute.Settings(), ShellIcons.Settings, R.string.nav_settings, needsSettings = true),
    )

private const val RAIL_WIDTH_DP = 68
private const val PANEL_MAX_WIDTH_DP = 300
private const val PANEL_PAD_V_DP = 10
private const val PROFILE_ROW_DP = 56
private const val NAV_GAP_DP = 14
private const val NOTCH_OUT_DP = 4
private const val NOTCH_RADIUS_DP = 17

private val GlassBase: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.card
private val GlassInk: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.ink
private val GlassInkMuted: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.inkMuted
private val GlassInkFaint: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.inkFaint

private class DrawerHlShape(val expand: () -> Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val r = androidx.compose.ui.util.lerp(size.height / 2f, with(density) { 16.dp.toPx() }, expand().coerceIn(0f, 1f))
        return androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r, r)),
        )
    }
}

private class DrawerPanelShape(val progress: () -> Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val corner = with(density) { 30.dp.toPx() }
        val body =
            androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(corner, corner)))
            }
        val k = ((progress() - 0.3f) / 0.5f).coerceIn(0f, 1f)
        if (k <= 0f) return androidx.compose.ui.graphics.Outline.Generic(body)
        val r = with(density) { NOTCH_RADIUS_DP.dp.toPx() } * k
        val cx = size.width + with(density) { NOTCH_OUT_DP.dp.toPx() }
        val cy = with(density) { (PANEL_PAD_V_DP + PROFILE_ROW_DP / 2).dp.toPx() }
        val hole =
            androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(cx, cy), r))
            }
        val out = androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, body, hole)
        return androidx.compose.ui.graphics.Outline.Generic(out)
    }
}

private fun Modifier.railCenter(expand: () -> Float, iconCenter: androidx.compose.ui.unit.Dp): Modifier =
    this.layout { measurable, cons ->
        val p = measurable.measure(cons)
        layout(p.width, p.height) {
            val shift = (1f - expand().coerceIn(0f, 1f)) * (p.width / 2f - iconCenter.toPx())
            p.place(shift.toInt(), 0)
        }
    }

@Suppress("NewApi")
@Composable
private fun rememberDrawerWindowBlur(): ((Float) -> Unit)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return null
    val wm = view.context.getSystemService(WindowManager::class.java) ?: return null
    if (!wm.isCrossWindowBlurEnabled) return null
    val maxPx = with(LocalDensity.current) { 26.dp.toPx() }.toInt()
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        onDispose { }
    }
    return remember(window) {
        { f: Float ->
            val attrs = window.attributes
            attrs.blurBehindRadius = (maxPx * f).toInt()
            window.attributes = attrs
        }
    }
}

@Suppress("NewApi")
@Composable
private fun HomeMenuDrawer(
    features: NavFeatures,
    current: AppRoute,
    anchor: androidx.compose.ui.geometry.Rect,
    onNavigate: (AppRoute) -> Unit,
    onTutorial: (() -> Unit)?,
    onPhotoShown: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val density = LocalDensity.current
    val anchorPx = remember { anchor }
    var dialogOrigin by remember { mutableStateOf(Offset.Zero) }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val navInsetPx = WindowInsets.navigationBars.getBottom(density)
    val windowH =
        remember {
            val wm = ctx.getSystemService(WindowManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.currentWindowMetrics.bounds.height() else ctx.resources.displayMetrics.heightPixels
        }
    val reservePx = with(density) { maxOf(8.dp.roundToPx(), navInsetPx) + 56.dp.roundToPx() + NAV_GAP_DP.dp.roundToPx() }
    val dialogH = (windowH - reservePx).coerceAtLeast(with(density) { 320.dp.roundToPx() })

    val railW = RAIL_WIDTH_DP.dp
    val avatarSizeDp = if (anchorPx.width > 0f) with(density) { anchorPx.width.toDp() } else maxOf(44.dp, MvTheme.dims.touch)
    val avatarPadDp = ((railW - 20.dp - avatarSizeDp) / 2).coerceAtLeast(0.dp)
    val leftPx = anchorPx.left - dialogOrigin.x - with(density) { (10.dp + avatarPadDp).toPx() }
    val topPx = anchorPx.top - dialogOrigin.y - with(density) { (PANEL_PAD_V_DP.dp + (PROFILE_ROW_DP.dp - avatarSizeDp) / 2).toPx() }
    val leftDp = with(density) { leftPx.toDp() }.coerceAtLeast(0.dp)
    val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val topDp = with(density) { topPx.toDp() }.coerceAtLeast(statusTop)
    val screenW = (LocalConfiguration.current.screenWidthDp * ctx.resources.displayMetrics.density / density.density).dp
    val expandedW = minOf(PANEL_MAX_WIDTH_DP.dp, screenW - leftDp - 24.dp).coerceAtLeast(railW)

    val progress = remember { Animatable(0f) }
    val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        id.my.aurely.app.designsystem.awaitFirstDraw()
        if (motion.reduce) progress.snapTo(1f) else progress.animateTo(1f, id.my.aurely.app.designsystem.MochyMotion.sheet())
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            drawerScope.launch {
                if (motion.reduce) progress.snapTo(0f) else progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f))
                onClose()
            }
        }
    }

    var collapsed by remember { mutableStateOf(true) }
    val expand = remember { Animatable(0f) }
    LaunchedEffect(collapsed) {
        val target = if (collapsed) 0f else 1f
        if (motion.reduce) expand.snapTo(target) else expand.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 320f))
    }
    val panelWidthPx: () -> Int = { with(density) { androidx.compose.ui.unit.lerp(railW, expandedW, expand.value).roundToPx() } }
    val expandNow: () -> Float = remember { { expand.value } }
    val panelShape = remember { DrawerPanelShape { progress.value } }

    val onSwipe: (Int) -> Unit = { dir ->
        if (dir > 0) collapsed = false else if (!collapsed) collapsed = true else close()
    }
    var dragX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val swipeThresholdPx = with(density) { 48.dp.toPx() }
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { delta -> dragX += delta }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        androidx.compose.runtime.SideEffect {
            dialogWindow?.let {
                it.setWindowAnimations(-1)
                it.setLayout(WindowManager.LayoutParams.MATCH_PARENT, dialogH)
                it.setGravity(android.view.Gravity.TOP)
                it.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
        }
        LaunchedEffect(Unit) { snapshotFlow { progress.value >= 0.3f }.collect { onPhotoShown(it) } }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onPhotoShown(false) } }
        val windowBlur = rememberDrawerWindowBlur()
        val glass = windowBlur != null
        LaunchedEffect(windowBlur) {
            val setBlur = windowBlur ?: return@LaunchedEffect
            snapshotFlow { progress.value.coerceIn(0f, 1f) }.collect { setBlur(it) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { dialogOrigin = it.positionOnScreen() }
                .drawerSwipeToClose(
                    state = dragState,
                    onStopped = { velocity ->
                        val d = dragX
                        dragX = 0f
                        if (d > swipeThresholdPx || velocity > 900f) onSwipe(1) else if (d < -swipeThresholdPx || velocity < -900f) onSwipe(-1)
                    },
                ),
        ) {
            val closeSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = (if (glass) 0.50f else 0.62f) * progress.value.coerceIn(0f, 1f))) }
                    .mvClickable(closeSource, true) { close() },
            )
            id.my.aurely.app.designsystem.MvDarkScope {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = leftDp, top = topDp, end = 22.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                val entries = mutableListOf<DrawerEntry>()
                for (item in DrawerItems) {
                    if (item.needsDownloads && !features.downloads) continue
                    if (item.needsSettings && !features.settings) continue
                    val label = stringResource(item.label)
                    entries += DrawerEntry(item.icon, label, item.route == current, false, item.section) { onNavigate(item.route); close() }
                }
                val togetherLabel = stringResource(R.string.together_title)
                entries.add(
                    minOf(2, entries.size),
                    DrawerEntry(id.my.aurely.app.ui.player.PlayerIcons.Headphones, togetherLabel, current == AppRoute.Together, false, null) {
                        val together = (ctx.applicationContext as id.my.aurely.app.AurelyApp).togetherModel
                        if (!together.inSession) together.offerMode(id.my.aurely.app.together.TogetherStartMode.Create)
                        onNavigate(AppRoute.Together)
                        close()
                    },
                )
                val friendsLabel = stringResource(R.string.friends_title)
                val friendLinks by id.my.aurely.app.friends.Friends.links.collectAsState()
                val unreadChat = friendLinks.any { it.unread }
                entries.add(
                    minOf(3, entries.size),
                    DrawerEntry(id.my.aurely.app.ui.player.PlayerIcons.Users, friendsLabel, false, false, null, dot = unreadChat, onClick = {
                        id.my.aurely.app.friends.Friends.screen.value = ""
                        close()
                    }),
                )
                val scrub = remember { DrawerScrub() }
                val listScroll = rememberScrollState()
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                val entriesNow = androidx.compose.runtime.rememberUpdatedState(entries)
                val lifted = scrub.hovered >= 0 || scrub.held >= 0

                val tc = MvTheme.colors
                val baseColor = tc.card.copy(alpha = if (glass) 0.62f else 0.95f)
                val sheen =
                    remember(tc) {
                        Brush.verticalGradient(
                            0f to tc.veil(0.14f),
                            0.5f to tc.veil(0.03f),
                            1f to Color.Transparent,
                        )
                    }
                val glow =
                    remember(tc) {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.7f to Color.Transparent,
                            1f to tc.accent.copy(alpha = 0.10f),
                        )
                    }
                val rim =
                    remember(tc) {
                        Brush.linearGradient(
                            listOf(
                                tc.accent.copy(alpha = 0.55f),
                                tc.veil(0.07f),
                                tc.veil(0.07f),
                                tc.accentSoft.copy(alpha = 0.40f),
                            ),
                        )
                    }
                val headPx = with(density) { (PANEL_PAD_V_DP * 2 + PROFILE_ROW_DP).dp.roundToPx() }
                Box {
                    Box(
                        Modifier
                            .graphicsLayer { alpha = (progress.value / 0.3f).coerceIn(0f, 1f) }
                            .shadow(28.dp, panelShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                            .background(baseColor, panelShape)
                            .background(sheen, panelShape)
                            .background(glow, panelShape)
                            .border(1.dp, rim, panelShape)
                            .clip(panelShape)
                            .layout { measurable, cons ->
                                val w = panelWidthPx()
                                val pl = measurable.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = cons.maxHeight))
                                val natural = pl.height
                                val h =
                                    if (natural <= headPx) {
                                        natural
                                    } else {
                                        (headPx + (natural - headPx) * progress.value).toInt().coerceIn(headPx, minOf(cons.maxHeight, natural + 24))
                                    }
                                layout(w, h) { pl.place(0, 0) }
                            },
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .androidxOnPanelPlaced(scrub)
                                .drawerScrubGesture(scrub, haptic, canScroll = { listScroll.maxValue > 0 }, onSwipe = onSwipe) { index -> entriesNow.value.getOrNull(index)?.onClick?.invoke() }
                                .padding(horizontal = 10.dp, vertical = PANEL_PAD_V_DP.dp),
                        ) {
                            if (features.settings) {
                                DrawerProfileRow(profile = id.my.aurely.app.ui.image.rememberDisplayProfile(), expand = expandNow, avatarSize = avatarSizeDp, startPad = avatarPadDp) {
                                    id.my.aurely.app.ui.settings.openMyProfileRequest = true
                                    onNavigate(AppRoute.Settings()); close()
                                }
                            } else {
                                Box(Modifier.height(PROFILE_ROW_DP.dp))
                            }
                            val dropPx = with(density) { 22.dp.toPx() }
                            Column(
                                Modifier
                                    .weight(1f, fill = false)
                                    .graphicsLayer {
                                        val p = progress.value.coerceIn(0f, 1f)
                                        alpha = ((p - 0.15f) / 0.6f).coerceIn(0f, 1f)
                                        translationY = -(1f - p) * dropPx
                                    },
                            ) {
                                val firstSection = entries.indexOfFirst { it.section != null }
                                Column(
                                    Modifier.weight(1f, fill = false).verticalScroll(listScroll),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    entries.forEachIndexed { i, e ->
                                        if (e.muted) return@forEachIndexed
                                        if (e.section != null) DrawerSection(stringResource(e.section), expandNow, showText = i == firstSection)
                                        DrawerRow(
                                            e.icon,
                                            e.label,
                                            e.active && !lifted,
                                            hovered = scrub.hovered == i || scrub.held == i,
                                            expand = expandNow,
                                            onPlaced = { scrub.coords[i] = it },
                                            onClick = e.onClick,
                                            dot = e.dot,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val toggleSource = remember { MutableInteractionSource() }
                    val toggleLabel = stringResource(if (collapsed) R.string.drawer_expand else R.string.drawer_collapse)
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    panelWidthPx() + (14 + NOTCH_OUT_DP - 28).dp.roundToPx(),
                                    (PANEL_PAD_V_DP + PROFILE_ROW_DP / 2 - 14).dp.roundToPx(),
                                )
                            }
                            .size(28.dp)
                            .graphicsLayer { alpha = ((progress.value - 0.3f) / 0.5f).coerceIn(0f, 1f) }
                            .mvPressScale(toggleSource, pressedScale = 0.9f)
                            .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                            .background(tc.accent, CircleShape)
                            .mvClickable(toggleSource, true) { collapsed = !collapsed }
                            .semantics { contentDescription = toggleLabel },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(14.dp).graphicsLayer { rotationZ = 180f * (1f - expand.value) }) {
                            val w = size.width
                            val h = size.height
                            val sw = 2.2.dp.toPx()
                            val ink = tc.onAccent
                            drawLine(ink, Offset(w * 0.62f, h * 0.14f), Offset(w * 0.30f, h * 0.50f), sw, StrokeCap.Round)
                            drawLine(ink, Offset(w * 0.30f, h * 0.50f), Offset(w * 0.62f, h * 0.86f), sw, StrokeCap.Round)
                        }
                    }

                    DrawerRailTooltip(scrub = scrub, entries = { entriesNow.value }, expand = expandNow, panelWidthPx = panelWidthPx)
                }
            }
            }
        }
        }
    }
}

@Composable
private fun DrawerSection(text: String, expand: () -> Float, showText: Boolean) {
    val c = MvTheme.colors
    Box(Modifier.fillMaxWidth().height(if (showText) 30.dp else 16.dp), contentAlignment = Alignment.CenterStart) {
        if (showText) {
            BasicText(
                text.uppercase(),
                style = MvTheme.type.caption.copy(fontSize = 10.5.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold, color = GlassInkFaint),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp).graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
            )
        }
        val line = if (showText) 0f else 1f
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(1.dp)
                .graphicsLayer {
                    val e = expand()
                    scaleX = androidx.compose.ui.util.lerp(0.46f, 1f, e)
                    alpha = if (showText) (1f - e * 2f).coerceIn(0f, 1f) else line
                }
                .background(MvTheme.colors.veil(0.16f)),
        )
    }
}

@Composable
private fun DrawerProfileRow(
    profile: id.my.aurely.app.ui.image.AccountProfileUi?,
    expand: () -> Float,
    avatarSize: androidx.compose.ui.unit.Dp,
    startPad: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = remember { DrawerHlShape(expand) }
    val avatarShape = MvTheme.shapes.control
    val name = profile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.drawer_account)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PROFILE_ROW_DP.dp)
            .mvPressScale(source, pressedScale = 0.97f)
            .clip(shape)
            .mvFocusRing(source, shape)
            .mvClickable(source, true, onClick)
            .padding(start = startPad),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.requiredSize(avatarSize)) {
            if (profile != null) {
                id.my.aurely.app.ui.image.ProfileAvatar(
                    photoUrl = profile.photoUrl,
                    name = profile.name,
                    size = avatarSize,
                    description = name,
                    localUri = profile.localAvatar,
                    shape = avatarShape,
                )
            } else {
                Box(Modifier.fillMaxSize().clip(avatarShape).background(MvTheme.colors.veil(0.12f), avatarShape), contentAlignment = Alignment.Center) {
                    MvIcon(HomeIcons.UserRound, null, tint = GlassInk, size = 22.dp)
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .background(Color(0xFF34C759), CircleShape)
                    .border(2.dp, GlassBase, CircleShape),
            )
        }
        Column(Modifier.weight(1f).graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) }) {
            BasicText(name, style = MvTheme.type.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = GlassInk), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            profile?.email?.let {
                BasicText(it, style = MvTheme.type.caption.copy(fontSize = 11.5.sp, color = GlassInkMuted), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.padding(end = 6.dp).graphicsLayer { alpha = ((expand() - 0.5f) / 0.5f).coerceIn(0f, 1f) }) {
            MvIcon(ShellIcons.ChevronDown, null, tint = GlassInkMuted, size = 18.dp)
        }
    }
}

@Composable
private fun DrawerRailTooltip(
    scrub: DrawerScrub,
    entries: () -> List<DrawerEntry>,
    expand: () -> Float,
    panelWidthPx: () -> Int,
) {
    val c = MvTheme.colors
    var lastHover by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    if (scrub.hovered >= 0) lastHover = scrub.hovered
    val show = scrub.hovered >= 0 && expand() < 0.3f
    val alpha by animateFloatAsState(if (show) 1f else 0f, tween(120), label = "railTip")
    val label = entries().getOrNull(lastHover)?.label
    if (alpha < 0.01f || label == null) return
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .layout { measurable, _ ->
                val p = measurable.measure(Constraints())
                val r = scrub.rectOf(lastHover)
                layout(p.width, p.height) {
                    if (r != null) p.place(panelWidthPx() + 10.dp.roundToPx(), (r.top + r.height / 2f - p.height / 2f).toInt())
                }
            }
            .graphicsLayer { this.alpha = alpha }
            .shadow(8.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .background(GlassBase.copy(alpha = 0.95f), shape)
            .background(MvTheme.colors.veil(0.06f), shape)
            .border(1.dp, MvTheme.colors.accent.copy(alpha = 0.30f), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        BasicText(label, style = MvTheme.type.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = GlassInk), maxLines = 1, softWrap = false)
    }
}

private fun Modifier.drawerSwipeToClose(
    state: androidx.compose.foundation.gestures.DraggableState,
    onStopped: suspend (velocity: Float) -> Unit,
): Modifier =
    this.draggable(
        state = state,
        orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
        onDragStopped = { velocity -> onStopped(velocity) },
    )

private class DrawerEntry(val icon: ImageVector, val label: String, val active: Boolean, val muted: Boolean, val section: Int?, val dot: Boolean = false, val onClick: () -> Unit)

private class DrawerScrub {
    var hovered by mutableStateOf(-1)

    var held by mutableStateOf(-1)
    var panel: androidx.compose.ui.layout.LayoutCoordinates? = null
    val coords = mutableMapOf<Int, androidx.compose.ui.layout.LayoutCoordinates>()

    fun rectOf(i: Int): androidx.compose.ui.geometry.Rect? {
        val panel = panel?.takeIf { it.isAttached } ?: return null
        val c = coords[i]?.takeIf { it.isAttached } ?: return null
        val origin = panel.positionInRoot()
        val b = c.boundsInRoot()
        return androidx.compose.ui.geometry.Rect(b.left - origin.x, b.top - origin.y, b.right - origin.x, b.bottom - origin.y)
    }

    fun indexAt(p: androidx.compose.ui.geometry.Offset): Int {
        val panel = panel?.takeIf { it.isAttached } ?: return -1
        val root = panel.positionInRoot() + p
        for ((i, c) in coords) {
            if (!c.isAttached) continue
            if (c.boundsInRoot().contains(root)) return i
        }
        return -1
    }
}

private fun Modifier.androidxOnPanelPlaced(scrub: DrawerScrub): Modifier =
    this.onGloballyPositioned { scrub.panel = it }

private fun Modifier.drawerScrubGesture(
    scrub: DrawerScrub,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    canScroll: () -> Boolean,
    onSwipe: (Int) -> Unit,
    onPick: (Int) -> Unit,
): Modifier =
    pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val first = scrub.indexAt(down.position)
            if (first < 0) return@awaitEachGesture
            scrub.held = -1
            scrub.hovered = first
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            var picked = -1
            var releasedToScroll = false
            var swiped = false
            try {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (canScroll() && !ch.isConsumed && scrub.hovered == first && kotlin.math.abs(ch.position.y - down.position.y) > slop && !ch.changedToUpIgnoreConsumed()) {
                        releasedToScroll = true
                        break
                    }
                    val dx = ch.position.x - down.position.x
                    val dy = ch.position.y - down.position.y
                    if (scrub.hovered == first && kotlin.math.abs(dx) > slop * 3f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f && !ch.changedToUpIgnoreConsumed()) {
                        swiped = true
                        ch.consume()
                        onSwipe(if (dx > 0f) 1 else -1)
                        break
                    }
                    val up = ch.changedToUpIgnoreConsumed()
                    ch.consume()
                    if (up) {
                        picked = scrub.hovered
                        if (picked >= 0) {
                            scrub.held = picked
                            onPick(picked)
                        }
                        break
                    }
                    val idx = scrub.indexAt(ch.position)
                    if (idx >= 0 && idx != scrub.hovered) {
                        scrub.hovered = idx
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    }
                }
            } finally {
                scrub.hovered = -1
                scrub.held = if (releasedToScroll || swiped) -1 else picked
            }
        }
    }

@Composable
private fun DrawerRow(
    icon: ImageVector,
    label: String,
    active: Boolean,
    muted: Boolean = false,
    hovered: Boolean = false,
    expand: () -> Float = { 1f },
    onPlaced: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = {},
    dot: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = remember { DrawerHlShape(expand) }
    val iconTarget =
        when {
            hovered || active -> c.accent
            muted -> GlassInkMuted
            else -> GlassInk
        }
    val iconTint by androidx.compose.animation.animateColorAsState(iconTarget, tween(MvTheme.motion.ms(70)), label = "drawerTint")
    val textTint = if (muted) GlassInkMuted else GlassInk
    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned(onPlaced)
            .heightIn(min = maxOf(48.dp, MvTheme.dims.touch))
            .clip(shape)
            .mvFocusRing(source, shape)
            .mvClickable(source, true, onClick)
            .padding(horizontal = 12.dp)
            .railCenter(expand, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            MvIcon(icon, null, tint = iconTint, size = 24.dp)
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(textTint, androidx.compose.foundation.shape.CircleShape))
        }
        BasicText(
            label,
            style = MvTheme.type.bodyMedium.copy(fontSize = 16.sp, color = textTint),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
        )
    }
}

