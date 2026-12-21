package com.musicverse.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.playback.LyricsHost
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.LyricsState
import com.musicverse.shared.domain.lyrics.estimateActive
import com.musicverse.shared.domain.lyrics.lyricSyncFlow
import com.musicverse.shared.playerui.lyricDisplayText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Jendela lirik untuk mode ambient: satu baris aktif ([current], sama dengan strip kartu mini, termasuk sapuan per
 * kata) ditambah baris sebelum ([prev]) dan sesudahnya ([next]) sebagai bayangan buram. [index] = nomor baris aktif
 * (-1 = intro / keterangan), dipakai untuk menentukan arah animasi geser.
 */
@Immutable
data class AmbientLyricWindow(
    val index: Int,
    val prev: String?,
    val current: MiniLyric,
    val next: String?,
    /** True = lirik tanpa waktu (baris aktif hanya perkiraan); pelapis seperti overlay tidak boleh menyajikannya sebagai tersinkron. */
    val plain: Boolean = false,
    /** Kredit yang harus ikut tampil selama baris lirik ini tampil. */
    val credit: com.musicverse.shared.playerui.LyricCredit? = null,
)

/**
 * Padanan [rememberMiniLyricLine] untuk mode ambient. Sumber yang sama persis (`LyricsHost.state`, `lyricSyncFlow`,
 * penyelarasan manual per lagu), jadi baris aktif di sini selalu sama dengan mini player dan pemutar penuh. Hanya
 * mengeluarkan nilai saat baris berganti. Selalu bernilai: saat belum ada lirik isinya keterangan redup (mencari / tidak
 * ada / instrumental / galat) tanpa baris tetangga.
 */
@Composable
fun rememberAmbientLyricWindow(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: com.musicverse.shared.domain.track.Track?,
    enabled: Boolean,
): AmbientLyricWindow {
    val texts =
        MiniLyricTexts(
            loading = stringResource(R.string.lyric_loading),
            none = stringResource(R.string.lyric_none),
            instrumental = stringResource(R.string.lyric_instrumental),
            error = stringResource(R.string.lyric_error),
            offline = stringResource(R.string.lyric_error_offline),
        )
    val idle = placeholderWindow(NO_LINE)
    val window by remember(track?.id, enabled, texts) {
        if (enabled && track != null) ambientLyricFlow(host, lyrics, track, texts) else flowOf(idle)
    }.collectAsState(initial = if (enabled && track != null) placeholderWindow(texts.loading) else idle)
    return window
}

private fun placeholderWindow(text: String) = AmbientLyricWindow(-1, null, MiniLyric.Text(text, dim = true), null)

/** Teks baris terdekat yang tidak kosong dari [from] ke arah [step] (-1 = sebelum, +1 = sesudah); null bila tak ada. */
private fun neighbor(
    texts: List<String>,
    from: Int,
    step: Int,
): String? {
    var i = from + step
    while (i in texts.indices) {
        val t = texts[i].trim()
        if (t.isNotEmpty()) return lyricDisplayText(t)
        i += step
    }
    return null
}

/** Sumber jendela lirik, juga dipakai tanpa UI (pratinjau lirik di notifikasi layar kunci): satu mesin untuk semua. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun ambientLyricFlow(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: com.musicverse.shared.domain.track.Track,
    texts: MiniLyricTexts,
): Flow<AmbientLyricWindow> =
    lyrics.state(track).flatMapLatest<LyricsState, AmbientLyricWindow> { state ->
        when (state) {
            LyricsState.Idle, LyricsState.Loading -> flowOf(placeholderWindow(texts.loading))
            is LyricsState.Error -> flowOf(placeholderWindow(if (state.offline) texts.offline else texts.error))
            is LyricsState.Ready ->
                when (val result = state.result) {
                    is LyricsResult.Synced ->
                        channelFlow<AmbientLyricWindow> {
                            val offsetFlow = lyrics.settings.offsetFlow(lyrics.settings.offsetKey(track))
                            val clock = SweepClock(host)
                            launch { offsetFlow.collect { clock.offset = it } }
                            lyricSyncFlow(result, positionFlow(host), durationFlow(host), offsetFlow).collect { frame ->
                                clock.timing = frame.timing
                                val lineTexts = frame.version.lines.map { it.text }
                                send(
                                    AmbientLyricWindow(
                                        index = frame.activeLine,
                                        prev = neighbor(lineTexts, frame.activeLine, -1),
                                        current = syncedLine(frame, clock),
                                        next = neighbor(lineTexts, frame.activeLine, +1),
                                        credit = com.musicverse.shared.playerui.lyricCredit(result.source, result.wordSynced, result.attribution),
                                    ),
                                )
                            }
                        }
                    is LyricsResult.Plain ->
                        combine(positionFlow(host), durationFlow(host)) { p, d -> estimateActive(result.lines, p, d) }
                            .distinctUntilChanged()
                            .map { index ->
                                val text = result.lines.getOrNull(index)?.let(::lyricDisplayText)
                                AmbientLyricWindow(
                                    index = index,
                                    prev = neighbor(result.lines, index, -1),
                                    current = if (text.isNullOrEmpty()) MiniLyric.Text(NO_LINE, dim = true) else MiniLyric.Text(text),
                                    next = neighbor(result.lines, index, +1),
                                    plain = true,
                                    credit = com.musicverse.shared.playerui.lyricCredit(result.source, false),
                                )
                            }
                    LyricsResult.Instrumental -> flowOf(placeholderWindow(texts.instrumental))
                    LyricsResult.None -> flowOf(placeholderWindow(texts.none))
                }
        }
    }.distinctUntilChanged()

/** Tinggi satu baris, dan gaya baris tetangga (buram, redup, sedikit lebih kecil). */
private val ROW_HEIGHT = 36.dp
private const val SIDE_ALPHA = 0.4f
private const val SIDE_BLUR_DP = 3f
private const val SIDE_SCALE = 0.92f

private class SlotStyle(
    val alpha: Float,
    val blurDp: Float,
    val scale: Float,
)

/** Gaya sebuah slot menurut posisinya: 0 = baris aktif, +-1 = tetangga, selebihnya = di luar (hilang). */
private fun slotStyle(pos: Int): SlotStyle =
    when (kotlin.math.abs(pos)) {
        0 -> SlotStyle(1f, 0f, 1f)
        1 -> SlotStyle(SIDE_ALPHA, SIDE_BLUR_DP, SIDE_SCALE)
        else -> SlotStyle(0f, SIDE_BLUR_DP, SIDE_SCALE)
    }

/**
 * Lirik mode ambient: tepat satu baris aktif di tengah (strip yang sama dengan kartu mini, WAJIB satu baris), satu
 * baris sebelumnya samar-buram di atasnya, dan satu baris berikutnya samar-buram di bawahnya.
 *
 * Saat baris berganti, ketiga baris bergeser satu langkah (pegas, seperti gulir di pemutar penuh) sambil gayanya
 * berpindah mulus: baris yang naik jadi aktif menajam, baris yang tadinya aktif memburam ke atas, baris baru muncul
 * dari bawah. Seek mundur menggeser ke arah sebaliknya. Gerak dikurangi: langsung berganti tanpa geser.
 */
@Composable
internal fun AmbientLyrics(
    window: AmbientLyricWindow,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduce = MvTheme.motion.reduce
    val c = MvTheme.colors
    val density = LocalDensity.current
    val rowPx = with(density) { ROW_HEIGHT.toPx() }

    // [cur] = jendela yang sedang ditata, [old] = jendela sebelumnya (sumber baris yang keluar), [dir] = arah geser.
    var cur by remember { mutableStateOf(window) }
    var old by remember { mutableStateOf<AmbientLyricWindow?>(null) }
    var dir by remember { mutableIntStateOf(1) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(window) {
        if (window == cur) return@LaunchedEffect
        val before = cur
        val moved = window.index != before.index
        dir = if (window.index >= before.index) 1 else -1
        old = before
        cur = window
        if (reduce || !moved) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = 1f, stiffness = 170f))
        }
    }

    val sideStyle = MvTheme.type.bodyMedium.copy(color = c.ink, fontSize = 15.sp, textAlign = TextAlign.Center)

    @Composable
    fun Slot(
        pos: Int,
        content: @Composable () -> Unit,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(ROW_HEIGHT)
                .graphicsLayer {
                    // Dibaca di fase layer (bukan komposisi): animasi tidak menyusun ulang baris.
                    val t = progress.value
                    val d = dir
                    val from = slotStyle(pos + d)
                    val to = slotStyle(pos)
                    // Kontainer setinggi 3 baris; baris aktif (pos 0) ada di baris tengah, jadi digeser satu baris dari atas.
                    translationY = (pos + 1) * rowPx + d * rowPx * (1f - t)
                    alpha = lerp(from.alpha, to.alpha, t)
                    val s = lerp(from.scale, to.scale, t)
                    scaleX = s
                    scaleY = s
                    val blurPx = if (reduce) 0f else lerp(from.blurDp, to.blurDp, t) * density.density
                    renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && blurPx > 0.1f && com.musicverse.app.designsystem.MvPerf.blurOn) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
                }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    }

    @Composable
    fun SideText(text: String) {
        BasicText(
            text,
            style = sideStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
        )
    }

    Box(modifier.fillMaxWidth().height(ROW_HEIGHT * 3)) {
        // Baris yang baru saja keluar (menjauh dari tengah sambil memudar); di diam sudah transparan.
        val leaving = old?.let { if (dir > 0) it.prev else it.next }
        if (leaving != null) Slot(pos = -2 * dir) { SideText(leaving) }
        cur.prev?.let { Slot(pos = -1) { SideText(it) } }
        Slot(pos = 0) {
            // Dipasang ulang tiap baris: strip mulai dari posisi awal tanpa animasi mundur (sama dengan kartu mini).
            key(cur.index, cur.current) {
                MiniLyricStrip(cur.current, playing = playing, fontSize = 18.sp)
            }
        }
        cur.next?.let { Slot(pos = 1) { SideText(it) } }
    }
}
