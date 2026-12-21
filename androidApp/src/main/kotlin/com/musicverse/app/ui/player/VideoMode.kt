package com.musicverse.app.ui.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvPerf
import com.musicverse.app.designsystem.mvSoftBlur
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.LocalMusicVideoFinder
import com.musicverse.app.download.OfflineVideoStore
import com.musicverse.shared.data.dto.YoutubeVideoStreamDto
import com.musicverse.shared.data.source.YoutubeStreamSession
import com.musicverse.shared.search.PODCAST_APPLE_ID_MARK
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.coroutines.CancellationException

/** Lebar kotak sampul minimum agar pil Audio/Video tampil (sampul kecil di baris info lirik penuh tidak memakainya). */
private val PILL_MIN_COVER_WIDTH = 200.dp

/**
 * Tepi atas/bawah bingkai video dilunakkan ke latar buram lewat topeng pada lapisan terpisah. Itu menggambar ulang satu
 * lapisan penuh tiap frame video; bila video masih terasa berat di HP lemah, ubah ke `false` (tepi jadi tegas, jauh lebih ringan).
 */
private const val FEATHER_VIDEO_EDGES = true

/** Jarak samping isi pemutar penuh; bingkai video dan latarnya melewati jarak ini sampai tepi layar. */
internal val FullPlayerSidePadding = 24.dp

/**
 * Status mode Video pemutar penuh, diangkat ke atas supaya SATU sumber dipakai bersama: pil Audio | Video di sampul,
 * panggung video selebar layar di [MvFullPlayer], dan layar penuh. Bawaan SELALU Audio dan video baru diunduh setelah
 * Video diketuk (hemat data seluler). Gagal memuat/memutar = kembali ke Audio dengan pesan singkat.
 *
 * [videoId] null = tidak ada video untuk lagu ini (pil tidak tampil).
 */
@Stable
class VideoModeState(
    val videoId: String?,
    val podcast: Boolean = false,
) {
    var wantVideo by mutableStateOf(false)
    var stream by mutableStateOf<YoutubeVideoStreamDto?>(null)
    var frameShown by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)

    /** Setelah galat pertama: putar lewat HTTP polos (tanpa potongan Range/cache) sebelum menyalahkan klien YouTube. */
    var plain by mutableStateOf(false)
        private set

    /** Satu pemutar video untuk panggung tegak dan layar penuh miring (diisi [VideoPlayerOwner]). */
    var coverPlayer by mutableStateOf<com.musicverse.app.ui.image.VideoCoverPlayer?>(null)

    internal var onFail: () -> Unit = {}

    /** Rincian galat pemutar terakhir (mis. "IO_BAD_HTTP_STATUS ... 403"); diisi sebelum [playbackError]. */
    internal var lastErrorDetail: String = ""

    /** Klien YouTube yang videonya gagal diputar pada percobaan ini. */
    internal val rejectedClients = mutableSetOf<String>()
    var attempt by mutableIntStateOf(0)
        private set

    fun select(video: Boolean) {
        wantVideo = video
        if (!video) {
            frameShown = false
            fullscreen = false
        }
    }

    /** URL ditolak/kedaluwarsa atau galat putar: buang agar ketukan Video berikutnya mengambil yang baru. */
    fun fail() {
        rejectedClients.clear()
        wantVideo = false
        frameShown = false
        fullscreen = false
        stream = null
        onFail()
    }

    /** Galat saat memutar: coba klien berikutnya dulu; menyerah hanya bila berkas offline atau semua klien sudah gagal. */
    fun playbackError() {
        val current = stream
        // 401/403/410 = server menolak URL ini. Jalur polos tak ada gunanya (hasilnya sama): langsung ganti klien.
        val rejected = REJECTED_STATUS.containsMatchIn(lastErrorDetail)
        if (current != null && current.url.startsWith("http") && !plain && !rejected) {
            plain = true
            frameShown = false
            return
        }
        if (current != null && current.url.startsWith("http") && rejectedClients.add(current.userAgent)) {
            frameShown = false
            stream = null
            attempt++
        } else {
            fail()
        }
    }
}

/**
 * Menyiapkan [VideoModeState] untuk lagu aktif.
 *  - Episode podcast: id lagu `ytpod:<videoId>` = id video YouTube-nya (tanpa tebakan judul).
 *  - Lagu biasa: hanya bila ada video klip resmi yang cocok ([com.musicverse.app.ui.image.LocalMusicVideoFinder], ketat),
 *    dan saklar "Sampul bergerak" menyala. Tanpa klip yang yakin cocok, pil TIDAK muncul.
 * Stream diambil sekali, hanya setelah Video diketuk.
 */
@Composable
fun rememberVideoMode(
    trackId: String,
    title: String,
    artist: String,
    durationSec: Int?,
    session: YoutubeStreamSession,
    offline: OfflineVideoStore? = null,
    offlineVideoId: String? = null,
): VideoModeState {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.player_video_unavailable)
    val isPodcast = trackId.startsWith(PODCAST_TRACK_PREFIX)
    val finder = LocalMusicVideoFinder.current
    val enabled = !MvTheme.motion.reduce
    // Video dari hasil Cari (`ytv-<id>`): id-nya sudah pasti, tidak perlu dicocokkan lewat judul.
    val pickedVideoId = if (trackId.startsWith("ytv-")) trackId.removePrefix("ytv-").ifBlank { null } else null
    val songVideoId by produceState<String?>(null, trackId, title, artist, durationSec, finder, enabled) {
        value = null
        // Lagu biasa (filter Music) TIDAK mencari klip YouTube lagi: yang bergerak di sampulnya hanya canvas. Video hanya
        // untuk lagu dari filter Video (`ytv-`) dan podcast. Ubah [SONG_VIDEO_PILL] ke true untuk menghidupkan pil lagi.
        if (SONG_VIDEO_PILL && !isPodcast && pickedVideoId == null && enabled && finder != null && title.isNotBlank()) {
            value = finder.find(title, artist, durationSec)
        }
    }
    // Episode terunduh punya id berupa kunci unduhan; videonya dikenali lewat [offlineVideoId] (berkas offline).
    val videoId =
        if (isPodcast) {
            // `apple.<id>` = episode yang hanya ada di Apple Podcasts: tidak ada video YouTube.
            trackId.removePrefix(PODCAST_TRACK_PREFIX).takeUnless { it.startsWith(PODCAST_APPLE_ID_MARK) }?.ifBlank { null }
        } else {
            offlineVideoId ?: pickedVideoId ?: songVideoId
        }
    val state =
        remember(trackId, videoId) {
            VideoModeState(videoId, isPodcast).also {
                it.onFail = { Toast.makeText(context, unavailable, Toast.LENGTH_SHORT).show() }
                // Yang diketuk memang video: langsung mode Video (pil Audio tetap bisa dipakai untuk kembali).
                if (pickedVideoId != null) it.select(true)
            }
        }

    // Cari URL stream (bukan datanya) lebih awal: sambil lagu berjalan, di latar. Saat Video diketuk, URL sudah ada dan
    // pemutar langsung dibuat. Data video tetap baru diunduh setelah Video diketuk (hemat data seluler). Gagal = diam saja;
    // ketukan Video nanti mengambil ulang seperti biasa.
    LaunchedEffect(state) {
        val id = state.videoId ?: return@LaunchedEffect
        if (state.stream != null) return@LaunchedEffect
        delay(STREAM_PREWARM_DELAY_MS)
        // Video sudah diketuk selama menunggu: pengambilan di bawah yang mengurusnya.
        if (state.stream != null || state.wantVideo) return@LaunchedEffect
        val found = resolveStream(id, state, offline, session) ?: return@LaunchedEffect
        if (state.stream == null) state.stream = found
    }
    // Ambil stream sekali per video bila belum ada, setelah Video diketuk. Batal otomatis bila kembali ke Audio/ganti lagu.
    LaunchedEffect(state, state.wantVideo, state.attempt) {
        val id = state.videoId ?: return@LaunchedEffect
        if (!state.wantVideo || state.stream != null) return@LaunchedEffect
        val found = resolveStream(id, state, offline, session)
        when {
            // Pengambilan awal (latar) sudah mengisinya lebih dulu: jangan ditimpa (URL berganti = pemutar dibuat ulang).
            state.stream != null -> Unit
            found == null -> state.fail()
            else -> state.stream = found
        }
    }
    return state
}

/** Video offline lebih dulu (tanpa internet, tanpa URL kedaluwarsa), lalu klien YouTube yang belum ditolak; null bila gagal. */
private suspend fun resolveStream(
    id: String,
    state: VideoModeState,
    offline: OfflineVideoStore?,
    session: YoutubeStreamSession,
): YoutubeVideoStreamDto? =
    offline?.streamFor(id)
        ?: try {
            session.videoStream(id, state.rejectedClients.toSet())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

/** Memegang pemutar video selama mode Video menyala; tampilan boleh berganti tanpa membuatnya dari awal. */
@Composable
fun VideoPlayerOwner(
    video: VideoModeState,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    speed: () -> Float,
) {
    val stream = video.stream ?: return
    if (!video.wantVideo) return
    androidx.compose.runtime.key(video, stream.url, video.plain) {
        val player =
            com.musicverse.app.ui.image.rememberVideoCoverPlayer(
                stream = stream,
                positionMs = positionMs,
                isPlaying = isPlaying,
                speed = speed,
                // frameShown dinyalakan texture panggung ([VideoStageFrame]); di sini hanya cadangan di bawah.
                onFirstFrame = {},
                onError = video::playbackError,
                plain = video.plain,
                onErrorDetail = {
                    video.lastErrorDetail = it
                },
            )
        // Cadangan: bingkai sudah tergambar di pemutar tetapi tak ada panggung yang memasangnya (mis. hanya sampul mini
        // yang tampil), jadi pil/sampul tidak boleh menunggu selamanya.
        androidx.compose.runtime.LaunchedEffect(player) {
            androidx.compose.runtime.snapshotFlow { player.shown }.first { it }
            delay(STAGE_FRAME_GRACE_MS)
            // Ada panggung yang sudah memasang video tetapi texture-nya belum menerima bingkai: jangan buka tabir (sampul memudar
            // menyingkap panggung kosong); beri waktu pemicu gambar ulang ([VideoCoverPlayer.nudgeFrame]) sebelum menyerah.
            if (!video.frameShown && player.surfaces > 0) delay(STAGE_FRAME_PATIENCE_MS)
            if (!video.frameShown) video.frameShown = true
        }
        androidx.compose.runtime.DisposableEffect(player) {
            video.coverPlayer = player
            onDispose { if (video.coverPlayer === player) video.coverPlayer = null }
        }
    }
}

/** Batas tunggu texture panggung menerima bingkai setelah pemutar melapor bingkai pertama; lewat ini, reveal jalan juga. */
private const val STAGE_FRAME_GRACE_MS = 1_200L

/** Tambahan waktu menunggu texture panggung menerima bingkai (pemicu gambar ulang berjalan di sela ini) sebelum reveal dipaksa. */
private const val STAGE_FRAME_PATIENCE_MS = 5_000L

/**
 * Jeda sebelum URL video diambil lebih awal, supaya tidak berebut jaringan dengan awal putar audio. Dulu 1,5 dtk: bila
 * Video diketuk tak lama sesudah lagu/episode mulai, pengambilan URL (visitorData + player + probe) baru mulai dan pengguna
 * menunggu seluruhnya. Yang diambil hanya URL (kecil), bukan data video, jadi 300 ms cukup memberi audio jalan lebih dulu.
 */
private const val STREAM_PREWARM_DELAY_MS = 300L

private val REJECTED_STATUS = Regex("""\b(401|403|410)\b""")

/** Pil Audio | Video untuk lagu biasa lewat pencarian klip YouTube. Mati: video hanya dari filter Video / podcast. */
private const val SONG_VIDEO_PILL = false

/** Kontrol di atas video/sampul (pil Audio | Video, tombol perbesar) pudar sendiri bila tidak disentuh selama ini. */
private const val CONTROLS_AUTO_HIDE_MS = 1_500L

/** Status tampil/sembunyi kontrol: [poke] memunculkannya lagi dan mengulang hitungan [CONTROLS_AUTO_HIDE_MS]. */
@Stable
internal class AutoHideControls {
    var visible by mutableStateOf(true)
        private set
    var tick by mutableIntStateOf(0)
        private set

    fun poke() {
        visible = true
        tick++
    }

    fun hide() {
        visible = false
    }
}

@Composable
internal fun rememberAutoHideControls(key: Any?): AutoHideControls {
    val state = remember(key) { AutoHideControls() }
    LaunchedEffect(state, state.visible, state.tick) {
        if (state.visible) {
            delay(CONTROLS_AUTO_HIDE_MS)
            state.hide()
        }
    }
    return state
}

/**
 * Pil Audio | Video di dasar SAMPUL (mode Audio), SELALU tampil selama lagu punya video (tidak lagi pudar sendiri: dulu
 * hilang 1,5 dtk setelah dibuka sehingga terlihat seperti tombolnya hilang). Di mode Video pil pindah ke panggung video.
 */
@Composable
fun BoxScope.VideoModePill(
    video: VideoModeState,
    /** Tetap tampil selama video yang baru diketuk masih memuat (segmen Video berputar), bukan lenyap begitu diketuk. */
    whileLoading: Boolean = false,
) {
    if (video.videoId == null) return
    if (video.wantVideo && !(whileLoading && !video.frameShown)) return
    BoxWithConstraints(Modifier.matchParentSize()) {
        if (maxWidth < PILL_MIN_COVER_WIDTH) return@BoxWithConstraints
        ModePill(
            videoSelected = video.wantVideo,
            loading = video.wantVideo && !video.frameShown,
            onSelect = {
                video.select(it)
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        )
    }
}

/**
 * Panggung video di antara header dan judul: bingkai selebar layar (sampai tepi kiri-kanan, melewati jarak samping),
 * rasio asli video (tidak dipangkas), tepi atas/bawahnya dilunakkan ke latar buram [VideoBackdrop]. Pil Audio | Video
 * di dasar area panggung (di bawah video), tombol layar penuh di kanannya.
 */
@Composable
internal fun VideoStageFrame(
    video: VideoModeState,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val stream = video.stream
    val ratio = stream?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
    // Kontrol pudar sendiri setelah 1,5 dtk; ketuk video memunculkannya lagi. Di layar penuh tidak ada kontrol sama sekali
    // (tombol perkecil sudah ada di samping titik tiga).
    val controls = rememberAutoHideControls(video)
    // Luar: seluruh area panggung. Video di tengah; kontrol di dasar area (tepat di atas judul), bukan di atas video.
    val (gestures, fast) = rememberVideoGestures(video.podcast && !video.fullscreen) { controls.poke() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .bleedHorizontal(FullPlayerSidePadding)
                .aspectRatio(ratio.coerceIn(0.56f, 2.4f))
                .then(gestures)
                .then(if (FEATHER_VIDEO_EDGES) Modifier.feather(top = 0.16f, bottom = 0.16f) else Modifier),
        ) {
            val coverPlayer = video.coverPlayer
            if (coverPlayer != null && !video.fullscreen) {
                // Reveal menunggu texture panggung ini menerima bingkai (bukan sekadar bingkai pertama di permukaan mana pun),
                // supaya sampul tidak memudar menyingkap panggung kosong.
                com.musicverse.app.ui.image.VideoCoverSurface(coverPlayer, Modifier.fillMaxSize(), onDrawn = { video.frameShown = true })
                // Peralihan sampul -> video bisa meninggalkan gambar beku di satu bingkai (normal lagi setelah pemutar dibuka ulang).
                // Sesudah peralihan selesai, seek ke posisi sekarang sekali, sama seperti saat permukaan video dipasang ulang.
                LaunchedEffect(coverPlayer, video.frameShown) {
                    if (video.frameShown) {
                        delay(700)
                        coverPlayer.nudgeFrame()
                    }
                }
            }
            if (fast) FastBadge(Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
            if (video.podcast && !video.fullscreen && controls.visible && !fast) {
                SkipButtons(Modifier.align(Alignment.Center), onUsed = controls::poke)
            }
        }
        if (!video.fullscreen) {
            androidx.compose.animation.AnimatedVisibility(
                visible = controls.visible,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300)),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Box(Modifier.fillMaxWidth().height(40.dp)) {
                    ModePill(
                        videoSelected = true,
                        loading = !video.frameShown,
                        onSelect = { controls.poke(); video.select(it) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MvIconButton(
                            PlayerIcons.Maximize,
                            stringResource(R.string.player_video_fullscreen),
                            { controls.poke(); video.fullscreen = true },
                            tint = Color.White,
                            boxSize = 40.dp,
                            iconSize = 20.dp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Latar panggung video: sampul diam yang diburamkan + peredup, menutup seluruh blok atas (dari tepi atas layar, di
 * bawah bilah status, sampai bawah nama artis) dan memudar ke latar pemutar di dasarnya. Dipasang dengan
 * `matchParentSize`; melebar sendiri ke kiri-kanan-atas sebesar [bleedTop].
 */
@Composable
internal fun VideoBackdrop(
    tint: Color,
    still: (@Composable BoxScope.() -> Unit)?,
    bleedTop: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .bleed(horizontal = FullPlayerSidePadding, top = bleedTop)
            .feather(top = 0f, bottom = 0.2f),
    ) {
        Box(Modifier.matchParentSize().background(tint.copy(alpha = 0.35f)))
        if (still != null && MvPerf.blurOn) {
            // Kabut murah (mvSoftBlur): disusun kecil lalu direntangkan, tanpa RenderEffect. Peredup di bawah menjaga teks terbaca.
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
                    .mvSoftBlur(),
                content = still,
            )
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.38f)))
        // Peredup bawah supaya judul + artis terbaca di atas latar terang.
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.45f to Color.Transparent, 0.9f to Color.Black.copy(alpha = 0.55f)),
            ),
        )
    }
}

@Composable
private fun ModePill(
    videoSelected: Boolean,
    loading: Boolean,
    onSelect: (video: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.42f)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillSegment(stringResource(R.string.player_mode_audio), selected = !videoSelected, spinner = false) { onSelect(false) }
        PillSegment(stringResource(R.string.player_mode_video), selected = videoSelected, spinner = loading) { onSelect(true) }
    }
}

@Composable
private fun PillSegment(
    label: String,
    selected: Boolean,
    spinner: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White.copy(alpha = 0.24f) else Color.Transparent)
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (spinner) MvSpinner(Color.White, 14.dp)
        BasicText(
            label,
            style = MvTheme.type.body.copy(color = Color.White, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        )
    }
}

/** Melebar [horizontal] ke kiri dan kanan di luar batas induk (menembus jarak samping); tinggi mengikuti anak. */
internal fun Modifier.bleedHorizontal(horizontal: Dp): Modifier =
    layout { measurable, constraints ->
        val h = horizontal.roundToPx()
        val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * h, maxWidth = constraints.maxWidth + 2 * h))
        layout(constraints.maxWidth, p.height) { p.place(-h, 0) }
    }

/** Seperti [bleedHorizontal] tetapi juga ke atas sebesar [top]; ukuran anak = ukuran induk + lebihan (dipakai bersama `matchParentSize`). */
internal fun Modifier.bleed(horizontal: Dp, top: Dp): Modifier =
    layout { measurable, constraints ->
        val h = horizontal.roundToPx()
        val t = top.roundToPx()
        val p = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * h, constraints.maxHeight + t))
        layout(constraints.maxWidth, constraints.maxHeight) { p.place(-h, -t) }
    }

/**
 * Memudarkan tepi atas/bawah (pecahan tinggi) ke transparan dengan topeng DstIn pada lapisan terpisah, supaya video
 * "melebur" ke latar buram, bukan berhenti di garis tegas. 0 = tepi itu tidak dipudarkan.
 */
internal fun Modifier.feather(top: Float, bottom: Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val stops = ArrayList<Pair<Float, Color>>(4)
            stops += (0f to if (top > 0f) Color.Transparent else Color.Black)
            if (top > 0f) stops += (top to Color.Black)
            if (bottom > 0f) stops += ((1f - bottom) to Color.Black)
            stops += (1f to if (bottom > 0f) Color.Transparent else Color.Black)
            drawRect(Brush.verticalGradient(*stops.toTypedArray()), blendMode = BlendMode.DstIn)
        }
