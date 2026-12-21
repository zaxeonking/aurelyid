package com.musicverse.app.ui.player

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.playback.LyricsHost
import com.musicverse.shared.domain.lyrics.LyricSourceId
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.LyricsState
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Jembatan menu titik tiga ("Lyrics source") -> pill sumber di layar lirik.
 * Menu cukup memanggil [requestOpen]; pill yang membuka dropdown-nya (dan layar lirik dibuka dulu bila masih sampul).
 */
object LyricsSourceUi {
    var pending by mutableStateOf(false)
        internal set

    /** Diisi FullPlayer: membuka layar lirik bila belum terbuka. */
    internal var showLyrics: (() -> Unit)? = null

    fun requestOpen() {
        showLyrics?.invoke()
        pending = true
    }
}

// ---- Ukuran / warna: ubah di sini saja ----
/** Tinggi pill (dan baris header dropdown). */
internal val SOURCE_PILL_HEIGHT = 46.dp

/** Tinggi tombol Close di bawah pil. */
private val SOURCE_CLOSE_HEIGHT = 32.dp

/** Jarak yang disisihkan di atas daftar lirik saat pil tampil (pil + tombol Close), supaya lirik tidak tertutup. */
internal val SOURCE_PILL_RESERVE = 100.dp

/** Tinggi maksimum seluruh kotak (pill + daftar) = pecahan tinggi layar. 0.5 = setengah halaman. */
private const val SOURCE_BOX_MAX_SCREEN_FRACTION = 0.5f

private val SOURCE_ROW_HEIGHT = 48.dp
private val SOURCE_BOX_MAX_WIDTH = 420.dp
private const val SOURCE_BOX_ALPHA = 0.90f
private const val SCRIM_ALPHA = 0.40f

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val EaseInOutSoft = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

@Composable
internal fun LyricsSourcePicker(
    lyrics: LyricsHost,
    track: Track,
    state: LyricsState,
    pin: LyricSourceId?,
    shown: Boolean,
    onShownChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val scope = rememberCoroutineScope()

    var expanded by remember(track.id) { mutableStateOf(false) }
    var changing by remember(track.id) { mutableStateOf(false) }
    var selectedPin by remember(track.id) { mutableStateOf<LyricSourceId?>(null) }
    LaunchedEffect(pin) { selectedPin = pin }

    val allOptions = sourceOptions()
    val options = allOptions.filter { it.id != LyricSourceId.Word || selectedPin == LyricSourceId.Word }
    // Belum ada di map = masih dicek; null = gagal.
    val checks = remember(track.id) { mutableStateMapOf<LyricSourceId, LyricsResult?>() }

    // Permintaan dari menu titik tiga: tunggu layar lirik selesai muncul, lalu buka dropdown.
    val born = remember { SystemClock.uptimeMillis() }
    LaunchedEffect(LyricsSourceUi.pending) {
        if (LyricsSourceUi.pending) {
            val wait = 380L - (SystemClock.uptimeMillis() - born)
            if (wait > 0) delay(wait)
            onShownChange(true)
            expanded = true
            LyricsSourceUi.pending = false
        }
    }
    DisposableEffect(Unit) { onDispose { LyricsSourceUi.pending = false } }

    // Cek semua sumber saat dropdown dibuka, maksimal 4 sekaligus.
    LaunchedEffect(expanded, track.id) {
        if (!expanded) return@LaunchedEffect
        val gate = Semaphore(4)
        coroutineScope {
            allOptions.filter { it.id != LyricSourceId.Word && it.id !in checks }.forEach { option ->
                launch { gate.withPermit { checks[option.id] = lyrics.check(track, option.id) } }
            }
        }
    }

    BackHandler(enabled = expanded) { expanded = false }

    fun choose(source: LyricSourceId?) {
        if (changing) return
        val previous = selectedPin
        selectedPin = source
        changing = true
        scope.launch {
            val ok =
                try {
                    lyrics.choose(track, source)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    selectedPin = previous
                    false
                } finally {
                    changing = false
                }
            if (ok) {
                delay(if (reduce) 0 else 150)
                expanded = false
            }
        }
    }

    val headLabel =
        selectedPin?.let { id -> allOptions.firstOrNull { it.id == id }?.label }
            ?: stringResource(R.string.lyric_source_auto)
    val headDot =
        when {
            state is LyricsState.Ready && state.result != LyricsResult.None -> SOURCE_FOUND
            state is LyricsState.Error -> SOURCE_MISSING
            state is LyricsState.Ready -> SOURCE_MISSING
            else -> c.inkMuted
        }
    val headLoading = state == LyricsState.Loading || state == LyricsState.Idle

    // Disembunyikan ikut mode imersif (kontrol pemutar hilang), kecuali dropdown sedang terbuka.
    val hide = !shown || (LocalLyricsImmersive.current && !expanded)
    LaunchedEffect(shown) { if (!shown) expanded = false }

    Box(modifier.fillMaxSize()) {
        // Scrim: meredupkan lirik + ketuk di luar untuk menutup.
        val scrim by animateFloatAsState(
            if (expanded) SCRIM_ALPHA else 0f,
            tween(if (reduce) 0 else 280, easing = EaseInOutSoft),
            label = "sourceScrim",
        )
        // Beri tahu pemutar supaya tidak memotong scrim (lihat LocalLyricsScrimActive).
        val scrimHolder = LocalLyricsScrimActive.current
        val scrimVisible = scrim > 0.001f
        LaunchedEffect(scrimVisible) { scrimHolder?.value = scrimVisible }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { scrimHolder?.value = false } }
        if (scrimVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    // Digambar melewati batas kotak layar lirik (atas, kiri, kanan, bawah) supaya redupnya menyatu
                    // dengan tepi layar, bukan berbentuk kotak dengan tepi atas yang terlihat.
                    .drawBehind {
                        val bleed = 4000f
                        drawRect(
                            Color.Black.copy(alpha = scrim),
                            topLeft = Offset(-bleed, -bleed),
                            size = Size(size.width + bleed * 2f, size.height + bleed * 2f),
                        )
                    }
                    .then(
                        if (expanded) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { expanded = false }
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        AnimatedVisibility(
            visible = !hide,
            enter = fadeIn(tween(if (reduce) 0 else 260)) + slideInVertically(tween(if (reduce) 0 else 300, easing = EaseOutExpo)) { -it / 3 },
            exit = fadeOut(tween(if (reduce) 0 else 160)) + slideOutVertically(tween(if (reduce) 0 else 200)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val screenH = LocalConfiguration.current.screenHeightDp.dp
            val listMax = (screenH * SOURCE_BOX_MAX_SCREEN_FRACTION - SOURCE_PILL_HEIGHT).coerceAtLeast(120.dp)
            val radius by animateDpAsState(
                if (expanded) 26.dp else SOURCE_PILL_HEIGHT / 2,
                tween(if (reduce) 0 else 320, easing = EaseOutExpo),
                label = "sourceRadius",
            )
            val shape = RoundedCornerShape(radius)
            val pressSource = remember { MutableInteractionSource() }
            val pressed by pressSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                if (pressed && !expanded) 0.97f else 1f,
                spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                label = "sourcePress",
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier
                    .widthIn(max = SOURCE_BOX_MAX_WIDTH)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(shape)
                    .background(c.card.copy(alpha = SOURCE_BOX_ALPHA))
                    .border(1.dp, c.veil(0.10f), shape),
            ) {
                // Header = pill. Satu wadah dengan daftar, jadi daftar "tumbuh" dari pill.
                val rotation by animateFloatAsState(
                    if (expanded) 180f else 0f,
                    spring(dampingRatio = 0.72f, stiffness = 420f),
                    label = "sourceChevron",
                )
                val description = stringResource(R.string.lyric_source_with, headLabel)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(SOURCE_PILL_HEIGHT)
                        .clickable(interactionSource = pressSource, indication = null) { expanded = !expanded }
                        .semantics { contentDescription = description }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(18.dp), contentAlignment = Alignment.CenterStart) {
                        if (changing) {
                            MvSpinner(color = c.ink, size = 14.dp)
                        } else {
                            StatusDot(color = headDot, pulsing = headLoading)
                        }
                    }
                    BasicText(
                        headLabel,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style =
                            MvTheme.type.bodyMedium.copy(
                                color = c.ink,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            ),
                    )
                    Box(Modifier.size(18.dp).graphicsLayer { rotationZ = rotation }, contentAlignment = Alignment.Center) {
                        MvIcon(PlayerIcons.ChevronDown, null, tint = c.inkMuted, size = 18.dp)
                    }
                }

                // Daftar sumber: tumbuh dengan pegas, baris masuk berurutan, scroll tanpa progress bar.
                AnimatedVisibility(
                    visible = expanded,
                    enter =
                        expandVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(if (reduce) 0 else 180)),
                    exit =
                        shrinkVertically(
                            animationSpec = tween(if (reduce) 0 else 240, easing = EaseInOutSoft),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(tween(if (reduce) 0 else 140)),
                ) {
                    val scroll = rememberScrollState()
                    val topFade by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, tween(160), label = "sourceTopFade")
                    val bottomFade by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, tween(160), label = "sourceBottomFade")
                    val surface = c.card.copy(alpha = SOURCE_BOX_ALPHA)
                    Box(Modifier.fillMaxWidth().heightIn(max = listMax)) {
                        Column(
                            Modifier.verticalScroll(scroll).padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            SourceRow(
                                index = 0,
                                label = stringResource(R.string.lyric_source_auto),
                                dot = headDot,
                                pulsing = false,
                                status = null,
                                selected = selectedPin == null,
                                enabled = !changing,
                                reduce = reduce,
                                onClick = { choose(null) },
                            )
                            options.forEachIndexed { i, option ->
                                val result = checks[option.id]
                                val checked = option.id in checks
                                val found = result != null && result != LyricsResult.None
                                val inUse = selectedPin == option.id
                                SourceRow(
                                    index = i + 1,
                                    label = option.label,
                                    dot =
                                        when {
                                            found -> SOURCE_FOUND
                                            checked -> SOURCE_MISSING
                                            else -> c.inkMuted
                                        },
                                    pulsing = !checked && option.id != LyricSourceId.Word,
                                    status =
                                        stringResource(
                                            when {
                                                !checked -> R.string.lyric_badge_checking
                                                result == null -> R.string.lyric_badge_failed
                                                result is LyricsResult.Synced && result.wordSynced -> R.string.lyric_badge_word
                                                result is LyricsResult.Synced -> R.string.lyric_badge_line
                                                result is LyricsResult.Plain -> R.string.lyric_badge_plain
                                                result == LyricsResult.Instrumental -> R.string.lyric_badge_instrumental
                                                else -> R.string.lyric_badge_not_found
                                            },
                                        ),
                                    selected = inUse,
                                    enabled = !changing,
                                    reduce = reduce,
                                    onClick = { choose(option.id) },
                                )
                            }
                        }
                        // Pudar tepi: petunjuk masih bisa digulir (pengganti progress bar).
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(18.dp)
                                .alpha(topFade)
                                .background(Brush.verticalGradient(listOf(surface, Color.Transparent))),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(28.dp)
                                .alpha(bottomFade)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, surface))),
                        )
                    }
                }
            }
            // Tombol tutup di bawah pil saat dropdown belum dibuka: menyembunyikan pil sama sekali.
            AnimatedVisibility(
                visible = !expanded,
                enter = fadeIn(tween(if (reduce) 0 else 220, delayMillis = 60)) + expandVertically(tween(if (reduce) 0 else 260, easing = EaseOutExpo)),
                exit = fadeOut(tween(if (reduce) 0 else 120)) + shrinkVertically(tween(if (reduce) 0 else 180)),
            ) {
                val closeSrc = remember { MutableInteractionSource() }
                val closePressed by closeSrc.collectIsPressedAsState()
                val closeScale by animateFloatAsState(
                    if (closePressed) 0.93f else 1f,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                    label = "closePress",
                )
                val closeDesc = stringResource(R.string.action_close)
                Row(
                    Modifier
                        .padding(top = 8.dp)
                        .graphicsLayer {
                            scaleX = closeScale
                            scaleY = closeScale
                        }
                        .height(SOURCE_CLOSE_HEIGHT)
                        .clip(CircleShape)
                        .background(c.card.copy(alpha = SOURCE_BOX_ALPHA))
                        .border(1.dp, c.veil(0.10f), CircleShape)
                        .clickable(interactionSource = closeSrc, indication = null) { onShownChange(false) }
                        .semantics { contentDescription = closeDesc }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MvIcon(MvIcons.Close, null, tint = c.inkMuted, size = 14.dp)
                    BasicText(closeDesc, style = MvTheme.type.bodyMedium.copy(color = c.inkMuted, fontSize = 13.sp))
                }
            }
            }
        }
    }
}

@Composable
private fun StatusDot(
    color: Color,
    pulsing: Boolean,
    size: Dp = 10.dp,
) {
    val reduce = MvTheme.motion.reduce
    val animated by animateColorAsState(color, tween(if (reduce) 0 else 320), label = "sourceDot")
    val pulse = rememberInfiniteTransition(label = "sourceDotPulse")
    val phase by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720, easing = EaseInOutSoft), RepeatMode.Reverse),
        label = "sourceDotPhase",
    )
    Box(
        Modifier
            .size(size)
            .graphicsLayer { alpha = if (pulsing && !reduce) phase else 1f }
            .clip(CircleShape)
            .background(animated),
    )
}

@Composable
private fun SourceRow(
    index: Int,
    label: String,
    dot: Color,
    pulsing: Boolean,
    status: String?,
    selected: Boolean,
    enabled: Boolean,
    reduce: Boolean,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors

    // Masuk berurutan: geser naik sedikit + pudar, jeda bertambah per baris (dibatasi).
    val reveal = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) {
            delay(50L + minOf(index, 9) * 26L)
            reveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 420f))
        }
    }

    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.975f else 1f,
        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "rowPress",
    )
    val bg by animateColorAsState(
        when {
            selected -> c.veil(0.12f)
            pressed -> c.veil(0.06f)
            else -> Color.Transparent
        },
        tween(200),
        label = "rowBg",
    )
    val shape = RoundedCornerShape(16.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .height(SOURCE_ROW_HEIGHT)
            .graphicsLayer {
                alpha = reveal.value
                translationY = (1f - reveal.value) * 10.dp.toPx()
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .clickable(interactionSource = press, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.CenterStart) { StatusDot(dot, pulsing) }
        BasicText(
            label,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style =
                MvTheme.type.bodyMedium.copy(
                    color = c.ink,
                    fontSize = 16.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
        )
        if (status != null) {
            BasicText(
                status,
                maxLines = 1,
                style = MvTheme.type.caption.copy(color = c.inkMuted, fontSize = 12.sp),
            )
        }
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (selected) MvIcon(MvIcons.Check, null, tint = c.ink, size = 16.dp)
        }
    }
}
