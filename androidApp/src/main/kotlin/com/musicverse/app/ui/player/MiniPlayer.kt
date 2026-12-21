package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.Canvas
import com.musicverse.app.designsystem.MvPlayingBars
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import com.musicverse.app.designsystem.MvDarkScope
import com.musicverse.app.ui.image.CoverAccentSync
import com.musicverse.app.ui.image.cachedCoverAccent
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.playerui.BUBBLE_SIZE
import com.musicverse.shared.playerui.MiniSide

/**
 * `true` selagi kartu sedang menggulir jadi disc / disc terbang ke kartu: animasi per-frame yang dekoratif (sapuan karaoke)
 * berhenti menggambar ulang supaya lapisan kartu yang sedang dikomposit tidak dirender ulang tiap frame.
 */
internal val LocalMiniMotionFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * Mini player kartu (03 §9.6, HP): kartu membulat besar yang melayang. Dari atas ke bawah: pegangan seret, baris lirik
 * (ikon nada + baris aktif di tengah, pudar saat berganti; SELALU tampil dan menempel di kartu, [lyricLine] null = tanda nada; baris berwaktu disapu per kata dan digeser mengikuti kata aktif, teks panjang menggulir, lihat [MiniLyricStrip]) dan garis pemisah,
 * lalu sampul 56, judul + batang equalizer + artis, sebelumnya, putar/jeda bulat besar, berikutnya. Tanpa seek bar
 * (dibuang supaya kartu pendek; geser posisi lagu dari pemutar penuh). Semua warna dari token tema: permukaan `raised` + semburat dan garis `accent`, teks
 * `ink`/`inkMuted`, tombol putar `ink` di atas `bg`. Bentuk = `shapes.card` (ikut pengali radius tema).
 *
 * Tanpa state dan tanpa mengikat ke domain pemutar: layar yang memasangnya memberi nilai. Ketuk sampul/judul =
 * [onOpen] (membuka pemutar penuh).
 *
 * Belum: tata letak `lg` (grid `1fr/2fr/1fr`, `max-w-6xl`), animasi buka kartu dari gelembung (`card-from-right/left`,
 * 460 ms), dan transisi sampul mini-ke-penuh. Rancangan baru ini belum dilihat di perangkat.
 */
@Composable
private fun MiniPlayerBody(
    title: String,
    artist: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    lyricLine: MiniLyric? = null,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    /** Pelapor kotak sampul untuk animasi terbang ke pemutar penuh (MiniDock). */
    coverModifier: Modifier = Modifier,
    onPrevious: () -> Unit = {},
    /** true = tamu Dengar bareng: putar/jeda, sebelumnya, dan berikutnya diredupkan. */
    controlsLocked: Boolean = false,
    /** true = isi saja, tanpa bayangan/permukaan/garis (dipakai morph ke pemutar penuh). */
    bare: Boolean = false,
    audioFormatBadge: String? = null,
    /** Warna latar kartu (dari sampul). null = permukaan tema lama. */
    fill: Color? = null,
    /** Jumlah anggota bila sedang di room Listen Together: pil kecil (ikon siaran + jumlah) menggantikan ikon musik di kiri. */
    togetherListeners: Int? = null,
) {
    val c = MvTheme.colors
    // Legacy: rounded-[1.9rem_0.9rem_1.9rem_0.9rem] (bentuk daun, tidak ikut pengali radius).
    val shape = MvTheme.shapes.leaf(30.4.dp, 14.4.dp)
    val shadow = Color.Black.copy(alpha = 0.4f)
    val surface =
        if (bare) {
            Modifier
        } else {
            Modifier
                .shadow(12.dp, shape, ambientColor = shadow, spotColor = shadow)
                .then(
                    if (fill != null) {
                        // Latar PEJAL warna sampul (semua tema): tidak bening, tidak kaca.
                        Modifier
                            .background(fill, shape)
                            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.12f))), shape)
                            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                    } else {
                        Modifier
                            .mvSurface(MvSurfaceRole.Raised, shape, floating = true)
                            .background(
                                Brush.linearGradient(listOf(c.accent.copy(alpha = 0.10f), Color.Transparent, c.accent.copy(alpha = 0.14f))),
                                shape,
                            )
                            .border(1.dp, c.accent.copy(alpha = 0.25f), shape)
                    },
                )
        }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(surface)
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
    ) {
        // Pegangan seret: petunjuk bahwa kartu bisa ditarik ke atas (buka) atau ke bawah (tutup).
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(c.veil(0.25f))
                .clearAndSetSemantics { },
        )
        Box(Modifier.fillMaxWidth().height(30.dp)) {
            if (togetherListeners != null) {
                Row(
                    Modifier
                        .align(Alignment.CenterStart)
                        .clip(CircleShape)
                        .background(c.veil(0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MvIcon(PlayerIcons.Radio, contentDescription = null, tint = c.ink, size = 14.dp)
                    BasicText(togetherListeners.toString(), style = MvTheme.type.caption.copy(color = c.ink), maxLines = 1)
                }
            } else {
                MvIcon(
                    MvIcons.Music,
                    contentDescription = null,
                    tint = c.accent,
                    size = MvTheme.dims.icon,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            Crossfade(
                targetState = lyricLine ?: MiniLyric.Text(NO_LINE, dim = true),
                animationSpec = tween(MvTheme.motion.ms(220)),
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = if (togetherListeners != null) 56.dp else 32.dp),
                label = "miniLyric",
            ) { line ->
                MiniLyricStrip(line, playing = isPlaying)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(
            Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val source = remember { MutableInteractionSource() }
            val openLabel = stringResource(R.string.player_mini_open)
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .mvPressScale(source, pressedScale = 0.985f)
                        .mvFocusRing(source, MvTheme.shapes.thumb)
                        .mvClickable(source, true, onOpen)
                        .semantics(mergeDescendants = true) { contentDescription = "$openLabel: $title, $artist" },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val miniCoverShape = MvTheme.shapes.rowLarge
                MvCoverArt(
                    modifier =
                        coverModifier.drawWithContent {
                            drawContent()
                            val coverShape = miniCoverShape
                            drawOutline(
                                outline = coverShape.createOutline(size, layoutDirection, this),
                                color = c.accent.copy(alpha = 0.34f),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        },
                    size = 44.dp,
                    shape = miniCoverShape,
                    image = cover,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    com.musicverse.app.designsystem.MvMarqueeText(
                        title,
                        style = MvTheme.type.cardTitle.copy(color = c.ink),
                        active = true,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MvPlayingBars(playing = isPlaying, color = c.accent)
                        BasicText(
                            artist,
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        audioFormatBadge?.let { badge ->
                            BasicText(
                                badge.substringBefore(" · "), // mini: nama format saja
                                style = MvTheme.type.caption.copy(color = c.inkMuted, fontSize = 9.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(c.veil(0.12f))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            MvIconButton(PlayerIcons.SkipBackSolid, stringResource(R.string.action_previous), onPrevious, enabled = !controlsLocked, tint = c.ink.copy(alpha = 0.85f))
            MvPlayPauseButton(isPlaying, isLoading, onPlayPause, size = 44.dp, iconSize = 20.dp, container = c.ink, content = c.bg, guestMute = controlsLocked)
            MvIconButton(PlayerIcons.SkipNextSolid, stringResource(R.string.action_next), onNext, enabled = !controlsLocked, tint = c.ink.copy(alpha = 0.85f))
        }
    }
}

/** `#RRGGBB` -> [Color]; null bila bentuknya tak dikenali. */
private fun String.toMiniTint(): Color? = runCatching { Color(0xFF000000.toInt() or removePrefix("#").toInt(16)) }.getOrNull()

/** Gelapkan warna sampul yang terlalu terang supaya teks putih tetap terbaca. */
private fun Color.miniFill(): Color {
    val l = luminance()
    return if (l > 0.2f) lerp(this, Color.Black, (1f - 0.2f / l).coerceIn(0f, 0.8f)) else this
}

/**
 * Mini player kartu. Di SEMUA tema latar kartu = warna aksen dari sampul lagu aktif (pejal, bukan kaca) dengan teks
 * terang (isi dipasang di [MvDarkScope]). [bare] (morph ke pemutar penuh) memakai isi polos seperti dulu.
 */
@Composable
fun MvMiniPlayer(
    title: String,
    artist: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    lyricLine: MiniLyric? = null,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    coverModifier: Modifier = Modifier,
    onPrevious: () -> Unit = {},
    controlsLocked: Boolean = false,
    bare: Boolean = false,
    audioFormatBadge: String? = null,
    /** URL sampul lagu aktif untuk mengambil warna latar kartu. */
    coverUrl: String? = null,
    /** Dilapori warna latar kartu tiap berubah (dipakai kotak morph pemutar penuh agar warnanya menyambung). */
    onFill: (Color) -> Unit = {},
    togetherListeners: Int? = null,
) {
    if (bare) {
        MiniPlayerBody(title, artist, isPlaying, isLoading, onOpen, onPlayPause, onNext, modifier, lyricLine, cover, coverModifier, onPrevious, controlsLocked, true, audioFormatBadge, null, togetherListeners)
        return
    }
    // Warna awal dibaca dari cache saat komposisi pertama (kartu dibuat ulang tiap pemutar penuh menutup); tanpa ini kartu mulai
    // dari aksen tema lalu bergeser ke warna sampul 260 ms kemudian = kedip aksen. Lagu yang belum ada di cache mempertahankan warna
    // lagu sebelumnya sampai warna barunya tiba, bukan melewati aksen tema.
    var coverHex by remember { mutableStateOf(cachedCoverAccent(coverUrl)) }
    CoverAccentSync(coverUrl = coverUrl, enabled = true, onAccent = { coverHex = it ?: coverHex })
    val base = (cachedCoverAccent(coverUrl) ?: coverHex)?.toMiniTint() ?: MvTheme.colors.accent
    val fill by animateColorAsState(base.miniFill(), tween(MvTheme.motion.ms(260), easing = MvTheme.motion.standard), label = "miniFill")
    androidx.compose.runtime.SideEffect { onFill(fill) }
    MvDarkScope {
        MiniPlayerBody(title, artist, isPlaying, isLoading, onOpen, onPlayPause, onNext, modifier, lyricLine, cover, coverModifier, onPrevious, controlsLocked, false, audioFormatBadge, fill, togetherListeners)
    }
}

/**
 * Gelembung [BUBBLE_SIZE] (mini player diringkas/saat papan ketik terbuka, PAR-MINI-04): piringan hitam. `bg-raised/95`,
 * cincin progres di pinggir luar (busur berputar saat memuat, `danger` saat galat), sampul bulat berputar di dalam cincin (12 dtk
 * per putaran) selama memutar dan berhenti di posisi terakhir saat jeda, lubang tengah 16 dp yang melebar jadi 28 dp
 * berisi ikon putar saat jeda. Lebar cincin 3 dp dan kecepatan putar **[?]**. [progress] 0..1.
 *
 * Sentuhan (ketuk/tahan/seret) dipasang pemanggil ([MvMiniDock]); di sini hanya keyboard dan semantik: ← → ganti
 * sisi, ↑ buka; TalkBack: ketuk dua kali = buka, aksi kustom = putar/jeda dan pindah sisi.
 */
@Composable
fun MvMiniBubble(
    progress: Float,
    title: String,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    loading: Boolean = false,
    paused: Boolean = false,
    error: Boolean = false,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    interactive: Boolean = true,
    onKeySide: (MiniSide) -> Unit = {},
    onKeyExpand: () -> Unit = {},
    onToggle: () -> Unit = {},
    onExpandClick: () -> Unit = {},
    /** Sudut piringan terkini ditulis ke `[0]` supaya disc yang terbang ke kartu (MiniDock) mulai dari sudut yang sama. */
    angleSink: FloatArray? = null,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.control
    val shadow = Color.Black.copy(alpha = 0.4f)
    val label = stringResource(R.string.player_mini_bubble, title) + ". " +
        stringResource(if (playing) R.string.player_bubble_hold_pause else R.string.player_bubble_hold_play)
    val leftLabel = stringResource(R.string.player_bubble_move_left)
    val rightLabel = stringResource(R.string.player_bubble_move_right)
    val toggleLabel = stringResource(if (playing) R.string.action_pause else R.string.action_play)
    val reduce = MvTheme.motion.reduce
    val spinning = playing && !loading && !reduce
    // Animasi putar HANYA berjalan saat dibutuhkan, dan nilainya dibaca di fase gambar (graphicsLayer/Canvas), tidak di
    // komposisi. Dulu dua animasi tak berujung selalu hidup dan `discAngle` dibaca di komposisi saat memutar, jadi seluruh
    // gelembung (yang melayang di atas SEMUA halaman saat digulir) disusun ulang di setiap frame selama musik main.
    val frozen = remember { FloatArray(1) }
    // Sudut piringan saat putaran dimulai/dilanjutkan: lanjut dari sudut berhenti terakhir (tanpa lompat).
    val baseAngle = remember(spinning) { frozen[0] }
    val discSpin: State<Float>? =
        if (spinning) {
            rememberInfiniteTransition(label = "bubbleSpin").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart),
                label = "disc",
            )
        } else {
            null
        }
    val arcSpin: State<Float>? =
        if (loading) {
            rememberInfiniteTransition(label = "bubbleArc").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                label = "arc",
            )
        } else {
            null
        }
    val holeSize by animateDpAsState(if (paused || loading) 28.dp else 16.dp, tween(MvTheme.motion.ms(200)), label = "hole")
    val interact =
        if (interactive) {
            Modifier
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) {
                        false
                    } else {
                        when (event.key) {
                            Key.DirectionLeft -> { onKeySide(MiniSide.Left); true }
                            Key.DirectionRight -> { onKeySide(MiniSide.Right); true }
                            Key.DirectionUp -> { onKeyExpand(); true }
                            else -> false
                        }
                    }
                }
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    onClick { onExpandClick(); true }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(toggleLabel) { onToggle(); true },
                            CustomAccessibilityAction(leftLabel) { onKeySide(MiniSide.Left); true },
                            CustomAccessibilityAction(rightLabel) { onKeySide(MiniSide.Right); true },
                        )
                }
        } else {
            Modifier.clearAndSetSemantics { }
        }
    // Cincin progres menempel di PINGGIR luar; piringan berada di dalam cincin (tidak tertutup busur).
    val bubbleSize = BUBBLE_SIZE.dp
    val ringStroke = 3.dp
    val discSize = bubbleSize - (ringStroke + 4.dp) * 2
    Box(
        modifier =
            modifier
                .size(bubbleSize)
                .shadow(10.dp, shape, ambientColor = shadow, spotColor = shadow)
                .clip(shape)
                .background(c.raised.copy(alpha = 0.95f), shape)
                .then(interact),
        contentAlignment = Alignment.Center,
    ) {
        // Piringan: sampul bulat 44 + kilau kerucut tipis.
        Box(
            Modifier
                .size(discSize)
                .alpha(mvAnimatedFloat(if (loading) 0.55f else 1f).value)
                .graphicsLayer {
                    val angle = if (discSpin != null) (baseAngle + discSpin.value) % 360f else frozen[0]
                    frozen[0] = angle
                    // Sudut terkini untuk disc yang terbang ke kartu (MiniDock) ditulis di sini, tiap frame gambar.
                    angleSink?.set(0, angle)
                    rotationZ = angle
                },
            contentAlignment = Alignment.Center,
        ) {
            MvCoverArt(size = discSize, round = true, image = cover)
            Box(
                Modifier
                    .size(discSize)
                    .clip(shape)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                c.veil(0.14f), Color.Transparent, c.veil(0.10f), Color.Transparent, c.veil(0.14f),
                            ),
                        ),
                    ),
            )
        }
        val ringColor = mvAnimatedColor(if (error) c.danger else c.accent).value
        Canvas(Modifier.fillMaxSize()) {
            val stroke = ringStroke.toPx()
            val radius = (size.minDimension - stroke) / 2f
            val topLeft = Offset(center.x - radius, center.y - radius)
            val box = Size(radius * 2, radius * 2)
            drawArc(c.veil(0.22f), 0f, 360f, useCenter = false, topLeft = topLeft, size = box, style = Stroke(stroke))
            if (loading) {
                // Jeda antar lagu / buffering: busur 28% berputar, bukan cincin posisi yang diam.
                drawArc(c.accent, (arcSpin?.value ?: 0f) - 90f, 360f * 0.28f, false, topLeft, box, style = Stroke(stroke, cap = StrokeCap.Round))
            } else {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = progress.coerceIn(0f, 1f) * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = box,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        // Lubang tengah piringan.
        Box(
            Modifier
                .size(holeSize)
                .clip(shape)
                .background(if (paused || loading) Color.Black.copy(alpha = 0.7f) else c.bg, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (paused) MvIcon(MvIcons.Play, contentDescription = null, tint = c.ink, size = 16.dp)
            if (loading) MvSpinner(color = c.ink, size = 16.dp)
        }
    }
}
