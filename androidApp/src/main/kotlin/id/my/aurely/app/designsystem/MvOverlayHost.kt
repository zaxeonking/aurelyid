package id.my.aurely.app.designsystem

import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.Animatable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch

/**
 * Host overlay (Fase 19.5): padanan `OverlayPortal` legacy (03 §9.6), akar overlay di atas SELURUH UI (mini player,
 * navigasi, pemutar penuh, antrean, toast). Pasang SEKALI di bawah [MvTheme], membungkus seluruh aplikasi.
 *
 * Perilaku bottom sheet (legacy `TrackMenuSheet`, `bg-black/60 animate-fade-in`, `animate-sheet-up`):
 * - scrim hitam 60% (fade 200 ms); ketuk scrim menutup (bila [MvOverlayController.showSheet] `dismissOnScrim`);
 * - kartu `max-w-md` (448 dp) di tengah bawah, sudut atas `2xl` + garis; masuk 480 ms, easing `--sheet-ease`;
 *   di layar lebar dan tablet (>= 600 dp): melayang `bottom-6` dengan semua sudut membulat;
 * - padding bawah `max(12 dp, inset navigasi)`;
 * - tombol Kembali menutup overlay paling atas; beberapa overlay bertumpuk (yang terakhir di atas);
 * - kurangi-gerakan: semua durasi 0 lewat [MvMotion.ms].
 *
 * Seret-untuk-tutup: tarik ke bawah dari mana saja (pegangan, judul, daftar di paling atas).
 *
 * Yang SENGAJA belum: panel kanan Antrean >= `lg` (butuh layout shell, Fase 20), animasi
 * pemutar penuh (digerakkan jari/pegas, Fase 23), predictive-back, penguncian fokus papan ketik.
 */
@Stable
class MvOverlayController {
    internal val entries = mutableStateListOf<MvOverlayEntry>()

    internal val hasOpen: Boolean get() = entries.any { it.open }

    /**
     * Menampilkan bottom sheet. [title] = judul panel untuk TalkBack. [content] menerima `dismiss`.
     * [onDismissed] dipanggil SETELAH animasi keluar selesai dan overlay dilepas.
     */
    fun showSheet(
        title: String,
        dismissOnScrim: Boolean = true,
        scrollable: Boolean = true,
        onDismissed: (() -> Unit)? = null,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): MvOverlayHandle {
        val entry = MvOverlayEntry(title, dismissOnScrim, scrollable, onDismissed, content)
        entries.add(entry)
        return MvOverlayHandle(entry)
    }

    /** Menutup overlay terbuka paling atas (dipanggil tombol Kembali). */
    fun dismissTop(afterDismissed: (() -> Unit)? = null) {
        val entry = entries.lastOrNull { it.open }
        if (entry == null) {
            afterDismissed?.invoke()
            return
        }
        if (afterDismissed != null) {
            val previous = entry.onDismissed
            entry.onDismissed = {
                previous?.invoke()
                afterDismissed()
            }
        }
        entry.dismiss()
    }
}

/** Pegangan untuk menutup satu overlay dari luar. Aman dipanggil berulang. */
@Stable
class MvOverlayHandle internal constructor(private val entry: MvOverlayEntry) {
    fun dismiss() = entry.dismiss()
}

internal class MvOverlayEntry(
    val title: String,
    val dismissOnScrim: Boolean,
    val scrollable: Boolean,
    var onDismissed: (() -> Unit)?,
    val content: @Composable (dismiss: () -> Unit) -> Unit,
) {
    /** `false` = sedang keluar; dilepas dari daftar setelah animasi keluarnya selesai. */
    var open by mutableStateOf(true)
        private set

    /** 0 = di bawah layar, 1 = terbuka penuh. */
    val slide = Animatable(0f, visibilityThreshold = 0.001f)

    /** Kepekatan scrim. */
    val fade = Animatable(0f)

    /** Jarak seret ke bawah (px, >= 0) dan tinggi kartu. Dibaca halaman di belakang (card stack) dan sheet di bawahnya (tumpukan). */
    val dragState = mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)

    /**
     * 0..1: seberapa "hadir" sheet ini. Naik saat masuk, turun saat keluar ATAU ditarik ke bawah. Dipakai halaman
     * (mengecil mengikuti jari) dan sheet di bawahnya (naik kembali ke ukuran penuh mengikuti jari).
     */
    val presence: Float
        get() {
            val dragged = if (height > 0f) (dragState.floatValue / height).coerceIn(0f, 1f) else 0f
            return slide.value.coerceIn(0f, 1f) * (1f - dragged)
        }

    fun dismiss() {
        open = false
    }
}

val LocalMvOverlays =
    staticCompositionLocalOf<MvOverlayController> { error("MvOverlayHost is not installed at the root") }

// Tablet (>= 600 dp) memakai sheet melayang seperti layar lebar, bukan sheet HP yang direntangkan.
private val WideBreakpoint = 600.dp

/** Sisa kecepatan lemparan daftar (px/dtk) yang cukup untuk langsung menutup sheet. */
private const val FLING_HANDOFF = 2500f

/** Tumpukan sheet: tiap tingkat menyusut sekian dan mengintip sekian di atas sheet yang menimpanya. */
private const val STACK_SCALE_STEP = 0.05f
private val STACK_PEEK = 12.dp
private val SheetMaxWidth = 448.dp

@Composable
fun MvOverlayHost(
    modifier: Modifier = Modifier,
    controller: MvOverlayController = remember { MvOverlayController() },
    /** false untuk host di dalam Dialog: tidak ikut menggerakkan halaman di belakang (counter global). */
    recedeBackground: Boolean = true,
    content: @Composable () -> Unit,
) {
    // Card stack (nomor 3): halaman di belakang mengecil + sudutnya membulat MENGIKUTI sheet teratas dan jari
    // (bukan sekadar nyala/mati). Dibaca `mvRecede()` di fase gambar, jadi tanpa recomposition per frame.
    LaunchedEffect(controller) {
        if (!recedeBackground) return@LaunchedEffect
        snapshotFlow { controller.entries.maxOfOrNull { it.presence } ?: 0f }
            .collect { MvChromeCounters.sheetProgress = it }
    }
    CompositionLocalProvider(LocalMvOverlays provides controller) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val wide = maxWidth >= WideBreakpoint
            val maxSheetHeight = maxHeight * 0.9f
            Box(Modifier.fillMaxSize()) { content() }
            controller.entries.forEach { entry ->
                key(entry) { OverlayLayer(entry, controller, wide, maxSheetHeight) }
            }
        }
    }
}

@Composable
private fun BoxScope.OverlayLayer(
    entry: MvOverlayEntry,
    controller: MvOverlayController,
    wide: Boolean,
    maxSheetHeight: Dp,
) {
    val motion = MvTheme.motion
    val c = MvTheme.colors

    // Didaftarkan saat sheet DIBUKA, jadi mengalahkan BackHandler halaman/pemutar di belakangnya.
    BackHandler(enabled = entry.open) { entry.dismiss() }
    
    // Isi sheet sudah tersusun di bawah layar (slide = 0); baru bergerak setelah frame pertamanya selesai. Saat
    // ditutup, lepas dari daftar hanya setelah animasi keluar selesai. Berganti arah di tengah jalan tetap mulus.
    LaunchedEffect(entry, entry.open) {
        val open = entry.open
        if (open) awaitFirstDraw()
        val target = if (open) 1f else 0f
        coroutineScope {
            launch {
                entry.fade.animateTo(
                    target,
                    if (motion.reduce) tween(motion.ms(if (open) 160 else 140), easing = motion.standard) else MochyMotion.fade(),
                )
            }
            launch {
                entry.slide.animateTo(
                    target,
                    if (motion.reduce) tween(motion.ms(if (open) 320 else 220), easing = motion.sheet)
                    else MochyMotion.sheet(0.001f),
                )
            }
        }
        if (!open) {
            controller.entries.remove(entry)
            entry.onDismissed?.invoke()
        }
    }

    val closeLabel = stringResource(R.string.action_close)
    // Seret-untuk-tutup: tarik pegangan/judul/area kosong ATAU daftar yang sudah di paling atas. Lepas melewati 30%
    // tinggi atau lemparan cepat = tutup, selain itu pegas kembali.
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var dragY by entry.dragState
    var sheetHeight by remember(entry) { mutableFloatStateOf(0f) }
    val travel = if (sheetHeight > 0f) sheetHeight else with(density) { maxSheetHeight.toPx() }
    val settle: suspend (Float) -> Unit = { velocityY ->
        if (dragY > travel * 0.3f || velocityY > 1500f) {
            // Pegas tanpa pantulan yang membawa kecepatan jari (pola `SwipeBackLayout` Metrolist), bukan tween yang
            // mengabaikan lemparan. Kurangi-gerakan = langsung.
            val dismissSpec: AnimationSpec<Float> =
                if (motion.reduce) {
                    snap()
                } else {
                    MochyMotion.sheet(1f)
                }
            animate(dragY, travel, velocityY.coerceAtLeast(0f), dismissSpec) { v, _ -> dragY = v }
            entry.dismiss()
        } else {
            animate(dragY, 0f, velocityY, MochyMotion.sheet()) { v, _ -> dragY = v }
        }
    }
    val dragConnection =
        remember(entry) {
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

                // Nested scroll (nomor 5): daftar yang dilempar ke bawah sampai mentok di paling atas menyerahkan SISA
                // kecepatannya ke sheet, jadi lemparan kencang langsung membawa sheet turun (bukan berhenti kaku).
                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (available.y > FLING_HANDOFF) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }
    // Tumpukan (nomor 6): sheet di bawah yang masih terbuka + kedalamannya (jumlah kehadiran sheet di atasnya).
    val hasBelow by remember(entry) { derivedStateOf { controller.entries.indexOf(entry) > 0 } }
    val stackDepth by remember(entry) {
        derivedStateOf {
            val i = controller.entries.indexOf(entry)
            if (i < 0) 0f else controller.entries.drop(i + 1).sumOf { it.presence.toDouble() }.toFloat().coerceIn(0f, 3f)
        }
    }
    run {
        val scrimSemantics =
            if (entry.dismissOnScrim) {
                Modifier.semantics(mergeDescendants = true) {
                    contentDescription = closeLabel
                    role = Role.Button
                    onClick {
                        entry.dismiss()
                        true
                    }
                }
            } else {
                Modifier
            }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val dragged = (dragY / travel).coerceIn(0f, 1f)
                    // Sheet kedua+ memakai scrim tipis: halaman sudah digelapkan scrim sheet pertama, yang ini cukup meredupkan sheet di bawahnya.
                    val base = if (hasBelow) 0.24f else 0.6f
                    drawRect(Color.Black.copy(alpha = base * (1f - dragged) * entry.fade.value.coerceIn(0f, 1f)))
                }
                .pointerInput(entry) { detectTapGestures { if (entry.dismissOnScrim) entry.dismiss() } }
                .then(scrimSemantics),
        )
    }

    val shape = if (wide) RoundedCornerShape(MvTheme.shapes.sheetRadius) else MvTheme.shapes.sheet
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = if (wide) 16.dp else maxOf(12.dp, navInset)
    // Papan ketik terbuka (mis. kolom "Nama playlist"): sheet naik di atasnya dan tingginya dibatasi ke ruang yang
    // tersisa; isinya sudah bisa digulir ([MvOverlayEntry.scrollable]) dan kolom yang fokus otomatis digulir ke terlihat.
    val imeInset = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val sheetMaxHeight =
        if (imeInset > 0.dp) minOf(maxSheetHeight, maxSheetHeight / 0.9f - imeInset - 24.dp) else maxSheetHeight
    val shadowColor = Color.Black.copy(alpha = 0.6f)
    Box(Modifier.align(Alignment.BottomCenter)) {
        Box(
            Modifier
                .imePadding()
                .padding(bottom = if (wide) 24.dp else 0.dp)
                .widthIn(max = SheetMaxWidth)
                .fillMaxWidth()
                .onSizeChanged {
                    sheetHeight = it.height.toFloat()
                    entry.height = it.height.toFloat()
                }
                .semantics {
                    paneTitle = entry.title
                    isTraversalGroup = true
                    traversalIndex = -1f
                }
                // Menelan ketukan di kartu supaya tidak sampai ke scrim di bawahnya.
                .pointerInput(Unit) { detectTapGestures { } }
                .nestedScroll(dragConnection)
                // Harus SEBELUM graphicsLayer supaya koordinat sentuh tidak ikut bergeser bersama sheet.
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                    onDragStopped = { velocity -> scope.launch { settle(velocity) } },
                )
                .graphicsLayer {
                    val gap = if (wide) 24.dp.toPx() else 0f
                    var lift = 0f
                    val d = if (motion.reduce) 0f else stackDepth
                    if (d > 0f) {
                        // Sheet di bawah menyusut sedikit dan naik hingga tepi atasnya mengintip di atas sheet yang menimpanya.
                        val i = controller.entries.indexOf(entry)
                        val aboveMax = if (i < 0) 0f else controller.entries.drop(i + 1).maxOfOrNull { it.height } ?: 0f
                        lift = maxOf(aboveMax - size.height, 0f) * minOf(d, 1f) + STACK_PEEK.toPx() * d
                        val s = 1f - STACK_SCALE_STEP * d
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    translationY = dragY + (1f - entry.slide.value) * (size.height + gap) - lift
                }
                .shadow(24.dp, shape, ambientColor = shadowColor, spotColor = shadowColor),
        ) {
            MvSheetSurface(
                shape = shape,
                bottomPadding = bottomPadding,
                modifier = Modifier.border(1.dp, c.line, shape),
            ) {
                val scroll = if (entry.scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
                Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight).then(scroll)) {
                    entry.content { entry.dismiss() }
                }
            }
        }
    }
}
