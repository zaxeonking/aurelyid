package com.musicverse.app.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.GLASS_BLUR_RADIUS
import com.musicverse.app.designsystem.LocalMvBackdrop
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvBackdropBlur
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.supportsBlur
import com.musicverse.shared.designsystem.SurfaceStyle
import com.musicverse.shared.navigation.TopLevelTab
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

// Angka-angka di bawah disalin dari bilah navigasi Mochy (AppNavigation.kt, NavPill.kt, Press3D.kt, FrostedGlass.kt).

/** Tinggi bilah 64 dp (sama dengan sebelumnya, jadi tata letak mini player/halaman tidak bergeser). */
private val NAV_HEIGHT = 64.dp
private val NAV_MAX_WIDTH = 448.dp

/**
 * Margin kiri-kanan bilah di dalam dok. Dok sudah memberi 12 dp di tiap sisi (`MvAppShell`), jadi 0 = bilah selebar
 * kartu mini player (maks. 448 dp) seperti sebelum port Mochy. Mochy memakai 24 dp, yang membuat bilah jadi sempit
 * (12 + 24 = 36 dp per sisi); naikkan nilai ini bila ingin lebih ramping.
 */
private val NAV_SIDE_MARGIN = 0.dp

/** Pil sorot duduk 8 dp dari atas/bawah/ujung; separuh jarak antar-pil (4 dp) jadi padding baris, separuhnya di dalam tiap slot. */
private val PILL_INSET = 4.dp // v20: padding bilah 4 dp + lensa 56 dp = tinggi 64 dp (sebelumnya 8 dp -> pil hanya 48 dp)
private val PILL_GAP = 4.dp
private val ROW_PADDING = PILL_INSET - PILL_GAP / 2

/** Lebar bilah saat menciut jadi satu tombol bulat (Pengaturan, awal Together): sama dengan tingginya, jadi lingkaran. */
private val COLLAPSED_BAR_WIDTH = NAV_HEIGHT

/**
 * Node selebar penuh (rata tengah saat terbuka) yang lebar KOTAKNYA menyusut ke [collapsedWidth] dan bergeser ke tepi kiri
 * seiring [progress] (0 = bilah penuh, 1 = satu tombol di kiri), seperti bilah v20. Dekorasi setelah modifier ini ikut
 * ukuran yang menyusut. Lebar penuh dicatat di [fullSink] supaya isi tetap diukur selebar penuh ([pinnedFullWidth]).
 * Dibaca di fase layout: tanpa recomposition per frame.
 */
private fun Modifier.collapsingBarWidth(progress: () -> Float, fullMax: Dp, collapsedWidth: Dp, fullSink: IntArray): Modifier =
    layout { measurable, constraints ->
        val avail = constraints.maxWidth
        val full = min(avail, fullMax.roundToPx())
        fullSink[0] = full
        val p = progress()
        val w = (full + (collapsedWidth.roundToPx() - full) * p).roundToInt().coerceAtLeast(0)
        val placeable = measurable.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = constraints.maxHeight))
        val x = (((avail - full) / 2f) * (1f - p)).roundToInt()
        layout(avail, placeable.height) { placeable.place(x, 0) }
    }

/** Isi bilah selalu diukur selebar bilah PENUH walau kotak luarnya sedang menyusut. */
private fun Modifier.pinnedFullWidth(fullSink: IntArray): Modifier =
    layout { measurable, constraints ->
        val w = if (fullSink[0] > 0) fullSink[0] else constraints.maxWidth
        val placeable = measurable.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = constraints.maxHeight))
        layout(min(w, constraints.maxWidth), placeable.height) { placeable.place(0, 0) }
    }

/** Ikon tab yang tidak menyala (Mochy: 0,7). */
private const val UNLIT_ICON_ALPHA = 0.7f

/** Garis tepi 2 piksel nyata (bukan 2 dp), putih 5%. */
private const val OUTLINE_PX = 2f

// Sisi depan pil melompat ke tab baru lebih cepat dari sisi belakang: pil melar ke arah tab lalu mengendap.
private val PillLead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
private val PillTrail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)

// Naik di bawah jari sedikit melampaui target (seperti tetes diangkat); kembali lebih lembut.
private val PillRise = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
private val PillSettle = spring<Float>(dampingRatio = 0.7f, stiffness = 300f)

// Setelah ketukan biasa, klik tab yang memilih halaman; bila tak ada yang berubah sampai sini, pil kembali ke tab menyala.
private const val TAP_SETTLE_MS = 450L

/**
 * Bilah navigasi bawah gaya Mochy: pil panjang berisi ikon saja, margin kiri-kanan 24 dp, SATU pil sorot yang melar dari tab
 * ke tab (sisi depan lebih cepat), terangkat dan mengikuti jari saat disentuh/digeser, ikon aktif menyala penuh dan
 * lainnya redup, bilah miring tipis (3D) + ikon menciut saat ditekan, bayangan tipis dan garis tepi 2 px.
 *
 * Kaca blur mengikuti saklar `LIVE_BACKDROP_BLUR` (mati = latar kartu hampir pekat, ringan). [collapsed] dan [iconsOnly]
 * [collapsed] (Pengaturan, halaman awal Together): bilah menciut jadi satu lingkaran di kiri berisi ikon tab pemilik halaman
 * (seperti v20); tab lain memudar. [iconsOnly] dipertahankan agar pemanggil tidak berubah (bilah memang selalu ikon saja).
 */
@Composable
fun MvBottomNav(
    tabs: List<TopLevelTab>,
    selected: TopLevelTab,
    onSelect: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean = false,
    @Suppress("UNUSED_PARAMETER") iconsOnly: Boolean = false,
) {
    val c = MvTheme.colors
    val reduceMotion = MvTheme.motion.reduce
    val collapseState =
        animateFloatAsState(
            targetValue = if (collapsed) 1f else 0f,
            animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.92f, stiffness = 420f),
            label = "navCollapse",
        )
    val fullBar = remember { IntArray(1) }
    val shape = remember { RoundedCornerShape(50) }
    val count = tabs.size.coerceAtLeast(1)
    val selectedIndex = tabs.indexOf(selected).coerceAtLeast(0)
    val selectedIndexNow by rememberUpdatedState(selectedIndex)
    val pill = rememberNavPill(selectedIndex)
    val description = stringResource(R.string.nav_primary)
    val onSelectNow by rememberUpdatedState(onSelect)
    val tabsNow by rememberUpdatedState(tabs)

    val outlineStyle = c.surface == SurfaceStyle.Outline
    val backdrop = if (supportsBlur && (c.surface == SurfaceStyle.Glass || outlineStyle)) LocalMvBackdrop.current else null
    val glass = backdrop != null
    val blurModifier = if (backdrop != null) Modifier.mvBackdropBlur(backdrop, shape, GLASS_BLUR_RADIUS) else Modifier
    val shadowColor = Color.Black.copy(alpha = 0.35f)

    Box(modifier.fillMaxWidth().padding(horizontal = NAV_SIDE_MARGIN), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .collapsingBarWidth(progress = { collapseState.value }, fullMax = NAV_MAX_WIDTH, collapsedWidth = COLLAPSED_BAR_WIDTH, fullSink = fullBar)
                .height(NAV_HEIGHT)
                .press3D(maxTilt = 4f, pressedScale = 0.985f)
                .shadow(10.dp, shape, ambientColor = shadowColor, spotColor = shadowColor)
                .clip(shape)
                .then(blurModifier)
                // `raised` (lebih terang dari `card`) + tepi lebih tegas, supaya bilah terpisah dari latar halaman.
                .background(if (glass) (if (outlineStyle) c.bg else c.raised).copy(alpha = 0.80f) else c.raised.copy(alpha = 0.98f), shape)
                .drawWithContent {
                    drawContent()
                    val half = OUTLINE_PX / 2f
                    drawRoundRect(
                        color = c.veil(0.16f),
                        topLeft = Offset(half, half),
                        size = Size(size.width - OUTLINE_PX, size.height - OUTLINE_PX),
                        cornerRadius = CornerRadius((size.height / 2f - half).coerceAtLeast(0f)),
                        style = Stroke(OUTLINE_PX),
                    )
                }
                .selectableGroup()
                .semantics { contentDescription = description },
        ) {
          // Isi diukur selebar bilah penuh dan digeser ke kiri sehingga tab terpilih berhenti di tengah lingkaran.
          Box(
            Modifier
                .pinnedFullWidth(fullBar)
                .graphicsLayer {
                    val p = collapseState.value
                    if (p > 0f && fullBar[0] > 0) {
                        val rowPad = ROW_PADDING.toPx()
                        val lane = (fullBar[0] - 2f * rowPad) / count
                        val center = rowPad + (selectedIndexNow + 0.5f) * lane
                        translationX = -(center - COLLAPSED_BAR_WIDTH.toPx() / 2f) * p
                    }
                },
          ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = ROW_PADDING)
                    .navHighlight(pill, count, c.veil(0.10f)) { 1f - collapseState.value }
                    .navPillGesture(pill, count, { selectedIndexNow }) { index ->
                        tabsNow.getOrNull(index)?.let { onSelectNow(it) }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { i, tab ->
                    MvBottomNavItem(
                        tab = tab,
                        isSelected = tab == selected,
                        // Mochy: Home dan Search 22 dp, sisanya 24 dp.
                        iconSize = if (i < 2) 22.dp else 24.dp,
                        onPick = { onSelectNow(tab) },
                        // Menciut: hanya tab terpilih yang tinggal; yang lain memudar (di luar lingkaran juga terpotong).
                        fade = if (tab == selected) null else ({ 1f - collapseState.value }),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
          }
        }
    }
}

@Composable
private fun MvBottomNavItem(
    tab: TopLevelTab,
    isSelected: Boolean,
    iconSize: androidx.compose.ui.unit.Dp,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    fade: (() -> Float)? = null,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val source = remember { MutableInteractionSource() }
    val label = stringResource(tab.labelRes())
    val lit by animateFloatAsState(
        targetValue = if (isSelected) 1f else UNLIT_ICON_ALPHA,
        animationSpec = if (reduce) snap() else tween(200),
        label = "navTabLit",
    )
    Box(
        modifier =
            modifier
                .then(if (fade != null) Modifier.graphicsLayer { alpha = fade() } else Modifier)
                .mvFocusRing(source, RoundedCornerShape(50))
                .mvPressScale(source, 0.85f)
                .mvClickable(source, true, onPick)
                .semantics(mergeDescendants = true) {
                    role = Role.Tab
                    selected = isSelected
                    contentDescription = label
                    onClick {
                        onPick()
                        true
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(tab.icon(), contentDescription = null, tint = c.ink.copy(alpha = lit), size = iconSize)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Pil sorot (Mochy NavPill.kt)
// ---------------------------------------------------------------------------------------------------------------------

/** Posisi pil dalam satuan tab: sisi belakang dan depan, plus seberapa terangkat oleh jari. */
@Stable
private class NavPillState(initial: Int) {
    val start = Animatable(initial.coerceAtLeast(0).toFloat())
    val end = Animatable(initial.coerceAtLeast(0).toFloat())
    val lift = Animatable(0f)

    // Halaman tab baru disusun tepat di bingkai pil bergerak: pegas pil jalan di jam bingkai terbatas ([smoothFrames], seperti
    // Mochy) supaya meluncur melewatinya, bukan tertahan lalu meloncat ("nyangkut").
    suspend fun moveTo(target: Float) =
        smoothFrames {
            val movingRight = target > (start.value + end.value) / 2f
            launch { start.animateTo(target, if (movingRight) PillTrail else PillLead) }
            end.animateTo(target, if (movingRight) PillLead else PillTrail)
        }
}

@Composable
private fun rememberNavPill(selectedIndex: Int): NavPillState {
    val pill = remember { NavPillState(selectedIndex) }
    LaunchedEffect(selectedIndex) { pill.moveTo(selectedIndex.toFloat()) }
    return pill
}

/** Pil di belakang tab menyala; hanya dibaca di fase gambar, jadi tidak pernah merekomposisi bilah. */
private fun Modifier.navHighlight(pill: NavPillState, tabCount: Int, color: Color, fade: () -> Float = { 1f }): Modifier =
    drawBehind {
        if (tabCount == 0) return@drawBehind
        val slot = size.width / tabCount
        val halfGap = PILL_GAP.toPx() / 2f
        val inset = PILL_INSET.toPx()
        val left = pill.start.value * slot + halfGap
        val right = (pill.end.value + 1f) * slot - halfGap
        val top = inset
        val bottom = size.height - inset
        // Terangkat: membengkak sedikit melewati slotnya dan lebih terang, seolah naik dari bilah.
        val lift = pill.lift.value
        val grow = lift * 3.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = (color.alpha * (1f + 0.7f * lift)).coerceAtMost(1f) * fade().coerceIn(0f, 1f)),
            topLeft = Offset(left - grow, top - grow),
            size = Size((right - left) + grow * 2f, (bottom - top) + grow * 2f),
            cornerRadius = CornerRadius((bottom - top) / 2f + grow),
        )
    }

/** Jari di bilah mengangkat pil di bawahnya; geseran ke samping mengambil alih dari tab dan memilih tab tempat berakhir. */
private fun Modifier.navPillGesture(pill: NavPillState, tabCount: Int, selectedIndex: () -> Int, onPick: (Int) -> Unit): Modifier =
    pointerInput(pill, tabCount) {
        if (tabCount == 0) return@pointerInput
        coroutineScope {
            // Nomor sentuhan terbaru: pil yang menunggu dikembalikan ke tab menyala ([TAP_SETTLE_MS]) tidak boleh menyentak pil
            // yang sedang dipegang jari pada sentuhan berikutnya.
            var latestGesture = 0
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val gestureId = ++latestGesture
                val slot = size.width.toFloat() / tabCount
                fun tabAt(x: Float) = (x / slot - 0.5f).coerceIn(0f, tabCount - 1f)
                launch { smoothFrames { pill.lift.animateTo(1f, PillRise) } }
                launch { pill.moveTo(tabAt(down.position.x)) }
                var dragging = false
                var travel = 0f
                var x = down.position.x
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    travel += change.positionChange().x
                    x = change.position.x
                    if (!dragging && abs(travel) > viewConfiguration.touchSlop) dragging = true
                    if (dragging) {
                        // Mengambil gerakan di sini membatalkan tekan tab sendiri, jadi seretan tidak sekaligus mengetuk tab awalnya.
                        change.consume()
                        launch { pill.moveTo(tabAt(x)) }
                    }
                }
                launch { smoothFrames { pill.lift.animateTo(0f, PillSettle) } }
                val target = tabAt(x).roundToInt()
                launch { pill.moveTo(target.toFloat()) }
                if (dragging) {
                    onPick(target)
                } else {
                    launch {
                        delay(TAP_SETTLE_MS)
                        if (gestureId != latestGesture) return@launch
                        val lit = selectedIndex()
                        if (lit >= 0 && lit != target) pill.moveTo(lit.toFloat())
                    }
                }
            }
        }
    }

// ---------------------------------------------------------------------------------------------------------------------
// Miring 3D saat ditekan (Mochy Press3D.kt)
// ---------------------------------------------------------------------------------------------------------------------

private val TiltSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)

private fun Modifier.press3D(maxTilt: Float, pressedScale: Float): Modifier =
    composed {
        val scope = rememberCoroutineScope()
        val press = remember { Animatable(0f) }
        var normalized by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        this
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                        val bounds = this.size
                        if (bounds.width > 0 && bounds.height > 0) {
                            val p = down.position
                            normalized =
                                Offset(
                                    x = ((p.x / bounds.width) * 2f - 1f).coerceIn(-1f, 1f),
                                    y = ((p.y / bounds.height) * 2f - 1f).coerceIn(-1f, 1f),
                                )
                            size = bounds
                        }
                        scope.launch { press.animateTo(1f, TiltSpring) }
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.none { it.pressed }) break
                        }
                        scope.launch { press.animateTo(0f, TiltSpring) }
                    }
                }
            }.graphicsLayer {
                val t = press.value
                if (t > 0f) {
                    val s = 1f - (1f - pressedScale) * t
                    scaleX = s
                    scaleY = s
                    rotationX = -normalized.y * maxTilt * t
                    rotationY = normalized.x * maxTilt * t
                    cameraDistance = (size.width.takeIf { it > 0 }?.toFloat() ?: 1000f) * 3f
                    transformOrigin = TransformOrigin.Center
                }
            }
    }
