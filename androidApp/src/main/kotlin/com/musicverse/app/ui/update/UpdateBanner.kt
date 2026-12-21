package com.musicverse.app.ui.update

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.MvLogoMark
import com.musicverse.app.ui.settings.SettingsIcons
import com.musicverse.app.ui.settings.UpdateModel
import com.musicverse.app.ui.settings.UpdatePhase
import com.musicverse.app.ui.settings.UpdateUiState
import com.musicverse.shared.designsystem.SurfaceStyle
import com.musicverse.shared.update.releaseHighlight
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

// Semua warna kartu diambil dari tema aktif (mode terang/gelap, gaya permukaan, aksen), tidak ada warna tetap.

/** Ukuran awal pil (pecahan dari ukuran akhir) saat kartu baru "keluar" dari atas layar. */
private const val START_WIDTH = 0.30f
private const val START_HEIGHT = 0.42f

/**
 * Jarak kartu dari tepi bawah bar status. Kartu kini dipasang di lapisan atas `AppRoot` (di luar shell/halaman, supaya tidak
 * tertutup judul kecil halaman); inset bar status ditambahkan di sana lewat `statusBarsPadding()`, jadi TIDAK ditambah lagi
 * di sini (jangan dihitung dua kali). 8 dp = sejajar baris "Good evening" di Beranda; ubah untuk menggeser.
 */
private val TOP_GAP = 8.dp

/**
 * Kartu pembaruan bergaya notifikasi heads-up: pil kaca keluar dari tengah-atas layar (kecil, kosong), melebar sampai
 * penuh, isinya (ikon + teks) menyusul memudar masuk dari buram ke tajam, lalu dua tombol pil naik dari bawah kartu.
 * Tepinya bercahaya dengan gradasi yang terus berputar pelan. Tarik ke atas untuk menutup ("Nanti").
 *
 * Satu pola untuk semua tahap: ikon + baris kecil "MusicVerse versi", judul tahap, satu-dua baris penjelasan, lalu
 * tindakan. Saat mengunduh tampil batang progres tipis + persen di dalam kartu (tanpa tombol); selain itu tombol
 * "Nanti" (menutup sampai aplikasi dibuka lagi) dan tombol utama (Perbarui / Pasang / Coba lagi).
 * Taruh di tengah-atas ([Alignment.TopCenter]) di atas isi halaman; jarak ke bar status diurus oleh area halaman (lihat [TOP_GAP]).
 */
@Composable
fun UpdateBanner(
    state: UpdateUiState,
    model: UpdateModel,
    modifier: Modifier = Modifier,
) {
    val show = state.bannerVisible && state.release != null
    val motion = MvTheme.motion

    // Isi terakhir tetap tergambar selama animasi keluar (state sudah menyembunyikan banner).
    val holder = remember { arrayOfNulls<UpdateUiState>(1) }
    if (show) holder[0] = state
    val shown = holder[0] ?: state

    val grow = remember { Animatable(0f) }
    val content = remember { Animatable(0f) }
    val actions = remember { Animatable(0f) }
    var alive by remember { mutableStateOf(false) }

    LaunchedEffect(show) {
        if (show) {
            alive = true
            if (motion.reduce) {
                grow.snapTo(1f)
                content.snapTo(1f)
                actions.snapTo(1f)
            } else {
                coroutineScope {
                    // Pil melebar dari tengah-atas.
                    // Pegas kritis (tanpa pantulan): kecepatan berlanjut mulus, tidak ada "patah" di akhir seperti tween.
                    launch { grow.animateTo(1f, spring(dampingRatio = 1f, stiffness = 170f)) }
                    // Ikon + teks memudar masuk tumpang-tindih dengan pelebaran pil (tanpa jeda mati).
                    launch {
                        delay(240)
                        content.animateTo(1f, tween(420, easing = motion.standard))
                    }
                    // Tombol naik (pegas lembut, sedikit memantul) begitu kartu hampir penuh.
                    launch {
                        delay(520)
                        actions.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 260f))
                    }
                }
            }
        } else if (alive) {
            if (!motion.reduce) {
                coroutineScope {
                    launch { actions.animateTo(0f, tween(160, easing = motion.standard)) }
                    launch { content.animateTo(0f, tween(150, easing = motion.standard)) }
                    launch {
                        delay(40)
                        grow.animateTo(0f, tween(320, easing = motion.standard))
                    }
                }
            }
            alive = false
        }
    }
    if (!alive) return
    if (shown.release == null) return

    UpdateBannerCard(shown, model, grow, content, actions, modifier)
}

@Composable
private fun UpdateBannerCard(
    state: UpdateUiState,
    model: UpdateModel,
    grow: Animatable<Float, *>,
    content: Animatable<Float, *>,
    actions: Animatable<Float, *>,
    modifier: Modifier = Modifier,
) {
    val release = state.release ?: return
    val c = MvTheme.colors
    val uriHandler = LocalUriHandler.current
    val phase = state.phase
    val busy = phase == UpdatePhase.Downloading
    val ready = phase == UpdatePhase.Ready || phase == UpdatePhase.NeedPermission
    val failed = phase == UpdatePhase.Failed
    val percent = state.progress?.let { (it * 100).roundToInt() }
    // Aksen pekat di mode terang (aksen biasa terlalu pucat di atas kartu terang), aksen biasa di mode gelap.
    val tone = if (failed) c.danger else if (c.isDark) c.accent else c.accentDeep

    val title =
        stringResource(
            when {
                busy -> R.string.settings_update_downloading
                ready -> R.string.update_banner_eyebrow_ready
                failed -> R.string.update_banner_title_failed
                else -> R.string.update_banner_eyebrow_new
            },
        )
    val body: String? =
        when (phase) {
            UpdatePhase.Downloading -> null
            UpdatePhase.Ready -> stringResource(R.string.settings_update_ready)
            UpdatePhase.Failed -> stringResource(R.string.settings_update_failed)
            UpdatePhase.NeedPermission -> stringResource(R.string.update_banner_need_permission)
            else -> releaseHighlight(release.notes) ?: stringResource(R.string.update_banner_available_body)
        }
    // "0.5.1 -> 0.5.2" bila versi terpasang diketahui; selain itu hanya versi baru.
    val versions = state.installed?.takeIf { it != release.version }?.let { "$it → ${release.version}" } ?: release.version
    val actionIcon: ImageVector =
        when {
            ready -> MvIcons.Check
            failed -> SettingsIcons.RefreshCw
            else -> SettingsIcons.ArrowDown
        }
    val actionText =
        stringResource(
            when {
                ready -> R.string.settings_update_install
                failed -> R.string.settings_update_retry
                else -> R.string.settings_update_download
            },
        )
    val regionLabel = stringResource(R.string.update_banner_region)

    // Cincin menyala: sudut sapuan gradasi berputar tanpa henti (satu putaran 5 dtk), cahaya sedikit "bernapas".
    val infinite = rememberInfiniteTransition(label = "update-glow")
    val angle = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Restart),
        label = "update-glow-angle",
    )
    val breathe = infinite.animateFloat(
        initialValue = 0.8f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse),
        label = "update-glow-breathe",
    )

    // Cincin menyala mengikuti tema: aksen -> aksen lembut -> coral -> aksen dalam -> kembali ke aksen (mulus).
    val glowColors = remember(c.accent, c.accentSoft, c.coral, c.accentDeep) { listOf(c.accent, c.accentSoft, c.coral, c.accentDeep, c.accent) }
    // Melayang di atas halaman: kaca diblur bila didukung, selain itu nyaris pekat; gaya Garis dipaksa solid supaya
    // tulisan halaman di belakangnya tidak tembus.
    val solidSurface = c.surface == SurfaceStyle.Outline
    val shape = RoundedCornerShape(28.dp)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dismissDistance = with(density) { 40.dp.toPx() }
    val rise = with(density) { 14.dp.toPx() }
    // Kartu mengikuti jari saat ditarik ke atas, dan memantul kembali (pegas) bila tidak cukup jauh.
    var dragY by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    Column(
        modifier =
            modifier
                .padding(start = 12.dp, end = 12.dp, top = TOP_GAP)
                .widthIn(max = 448.dp)
                .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Kartu: ukuran digambar dari pil kecil ke penuh; glow + kaca ikut ukuran yang sedang tampil.
        Box(
            Modifier
                .growSize { grow.value }
                .graphicsLayer {
                    val g = grow.value
                    alpha = (g * 4f).coerceIn(0f, 1f)
                    translationY = -(1f - g) * rise + dragY
                }
                .glowBorder(glowColors, { angle.value }, { breathe.value }, c.isDark)
                .clip(shape)
                .mvSurface(MvSurfaceRole.Card, shape, floating = true, solid = solidSurface)
                .semantics { contentDescription = regionLabel }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragY < -dismissDistance) {
                                model.dismiss()
                            } else {
                                scope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { v, _ -> dragY = v } }
                            }
                        },
                        onDragCancel = {
                            scope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { v, _ -> dragY = v } }
                        },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            // Ke atas mengikuti jari; ke bawah ditahan (karet) supaya kartu tidak ikut turun jauh.
                            dragY = if (dy > 0f && dragY >= 0f) (dragY + dy * 0.2f).coerceAtMost(with(density) { 12.dp.toPx() }) else (dragY + dy).coerceAtMost(with(density) { 12.dp.toPx() })
                        },
                    )
                },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        // Tanpa blur animasi (mahal, penyebab patah-patah): cukup memudar + naik tipis.
                        val t = content.value.coerceIn(0f, 1f)
                        alpha = t
                        translationY = (1f - t) * rise * 0.5f
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppBadge()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        BasicText(
                            "Aurely · $versions",
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            title,
                            style = MvTheme.type.cardTitle.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (body != null) {
                            BasicText(
                                body,
                                style = MvTheme.type.bodyMedium.copy(color = if (failed) c.danger else c.inkMuted),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (busy) ProgressBlock(progress = state.progress, percent = percent, tone = tone)
            }
        }

        // Tombol pil: naik dari balik kartu (tinggi, alpha, dan skala mengikuti [actions]); tidak ada saat mengunduh.
        if (!busy) {
            Row(
                Modifier
                    .growHeight { actions.value }
                    .graphicsLayer {
                        val a = actions.value
                        alpha = a.coerceIn(0f, 1f)
                        translationY = -(1f - a) * rise
                        val s = 0.88f + 0.12f * a.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillAction(
                    text = stringResource(R.string.update_banner_later),
                    icon = MvIcons.Close,
                    tint = c.inkMuted,
                    onClick = model::dismiss,
                )
                PillAction(
                    text = actionText,
                    icon = actionIcon,
                    tint = if (failed) c.onDanger else c.onAccent,
                    fill = if (failed) c.danger else c.accent,
                    onClick =
                        if (ready) {
                            { model.install() }
                        } else {
                            { model.startDownload { url -> runCatching { uriHandler.openUri(url) } } }
                        },
                )
            }
        }
    }
}

/** Ikon aplikasi (kotak membulat gelap berisi logo), padanan ikon aplikasi di notifikasi sistem. */
@Composable
internal fun AppBadge() {
    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MvTheme.colors.bg, RoundedCornerShape(12.dp))
            .border(1.dp, MvTheme.colors.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        // Bloub (mood Notify: titik kabar) menggantikan logo di lencana; tidak menangkap ketukan karena banner bisa diketuk.
        com.musicverse.app.designsystem.Bloub(com.musicverse.app.designsystem.BloubMood.Notify, size = 32.dp, body = MvTheme.colors.accent, eye = MvTheme.colors.bg, playful = true, tappable = false)
    }
}

@Composable
internal fun PillAction(
    text: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    fill: Color? = null,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Row(
        modifier =
            Modifier
                .mvPressScale(source)
                .height(40.dp)
                .clip(shape)
                .then(
                    if (fill != null) Modifier.background(fill, shape) else Modifier.mvSurface(MvSurfaceRole.Raised, shape, floating = true, solid = true),
                )
                .mvClickable(source, true, onClick)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MvIcon(icon, contentDescription = null, tint = tint, size = 18.dp)
        BasicText(text, style = MvTheme.type.button.copy(color = if (fill != null) tint else c.ink), maxLines = 1)
    }
}

/** Ukuran digambar [START_WIDTH]/[START_HEIGHT] dari ukuran akhir sampai penuh; isi diukur penuh lalu dipotong di tengah. */
internal fun Modifier.growSize(progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val t = progress().coerceIn(0f, 1f)
        val w = (placeable.width * (START_WIDTH + (1f - START_WIDTH) * t)).roundToInt()
        val h = (placeable.height * (START_HEIGHT + (1f - START_HEIGHT) * t)).roundToInt()
        layout(w, h) { placeable.place((w - placeable.width) / 2, 0) }
    }

/** Tinggi tumbuh dari 0 ke penuh supaya tombol tidak mendorong tata letak sekaligus. */
internal fun Modifier.growHeight(progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val t = progress().coerceIn(0f, 1f)
        val h = (placeable.height * t).roundToInt()
        layout(placeable.width, h) { placeable.place(0, 0) }
    }

/**
 * Tepi bercahaya: gradasi sapuan ([colors], dari tema) diputar sebesar [angle] derajat, digambar sebagai garis tipis terang
 * di atas beberapa garis lebih lebar dan transparan (kesan cahaya tanpa blur). Digambar di luar klip kartu.
 */
internal fun Modifier.glowBorder(
    colors: List<Color>,
    angle: () -> Float,
    breathe: () -> Float,
    isDark: Boolean = true,
): Modifier =
    // drawWithCache: shader, matriks, dan lebar garis dibuat SEKALI per ukuran (bukan tiap frame); per frame hanya
    // memutar matriks shader dan menggambar. Mengurangi alokasi/GC yang membuat animasi terasa patah.
    drawWithCache {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val shader = android.graphics.SweepGradient(cx, cy, colors.map { it.toArgb() }.toIntArray(), null)
        val matrix = android.graphics.Matrix()
        val brush = ShaderBrush(shader)
        val corner = CornerRadius(min(28.dp.toPx(), size.minDimension / 2f))
        val k = if (isDark) 1f else 0.7f // mode terang: cahaya luar lebih tipis supaya tidak "kotor" di atas latar terang
        val layers = listOf(12.dp.toPx() to 0.10f * k, 7.dp.toPx() to 0.18f * k, 3.5.dp.toPx() to 0.38f * k, 1.8.dp.toPx() to 0.95f)
        onDrawWithContent {
            drawContent()
            matrix.setRotate(angle(), cx, cy)
            shader.setLocalMatrix(matrix)
            val glow = breathe()
            for ((width, alpha) in layers) {
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = corner,
                    style = Stroke(width),
                    alpha = (alpha * glow).coerceIn(0f, 1f),
                )
            }
        }
    }

/** Batang progres tipis + keterangan "Menyiapkan…"/persen di dalam kartu kaca. [progress] null = ukuran belum diketahui. */
@Composable
private fun ProgressBlock(
    progress: Float?,
    percent: Int?,
    tone: Color,
) {
    val c = MvTheme.colors
    val shown = mvAnimatedFloat((progress ?: 0f).coerceIn(0f, 1f), "update-progress", durationMs = 400).value
    val desc = stringResource(R.string.update_banner_progress)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(c.veil(0.16f), CircleShape)
                .semantics { contentDescription = desc },
        ) {
            Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(CircleShape).background(tone, CircleShape))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(
                stringResource(if (percent == null) R.string.update_banner_preparing else R.string.update_banner_keep_open),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (percent != null) {
                BasicText("$percent%", style = MvTheme.type.button.copy(color = tone), modifier = Modifier.semantics { contentDescription = "" })
            }
        }
    }
}
