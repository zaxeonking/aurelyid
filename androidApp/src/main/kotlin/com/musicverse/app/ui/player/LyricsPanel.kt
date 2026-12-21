package com.musicverse.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.playback.LyricsHost
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.domain.lyrics.LyricRomanizer
import com.musicverse.shared.domain.lyrics.LEAD_S
import com.musicverse.shared.domain.lyrics.LyricFrame
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricSourceId
import com.musicverse.shared.domain.lyrics.LyricTiming
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.LyricsState
import com.musicverse.shared.domain.lyrics.TimingMode
import com.musicverse.shared.domain.lyrics.estimateActive
import com.musicverse.shared.domain.lyrics.lyricSyncFlow
import com.musicverse.shared.domain.lyrics.lyricTime
import com.musicverse.shared.domain.lyrics.timingFor
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.playerui.LyricHeader
import com.musicverse.shared.playerui.LyricRowState
import com.musicverse.shared.playerui.calibratedOffset
import com.musicverse.shared.playerui.lyricAnchorIndex
import com.musicverse.shared.playerui.lyricCredit
import com.musicverse.shared.playerui.lyricDisplayText
import com.musicverse.shared.playerui.lyricHeader
import com.musicverse.shared.playerui.lyricParentIndex
import com.musicverse.shared.playerui.lyricRomanSweepAllowed
import com.musicverse.shared.playerui.lyricRowState
import com.musicverse.shared.playerui.lyricSeekSeconds
import com.musicverse.shared.playerui.lyricSweepAllowed
import com.musicverse.shared.playerui.nudgeOffset
import com.musicverse.shared.playerui.offsetLabel
import com.musicverse.shared.playerui.showOffsetControls
import com.musicverse.shared.playerui.tenthsText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit



/** Posisi ATAS baris aktif di layar, pecahan tinggi daftar (gaya Apple Music: sepertiga atas, bukan tengah). */
private const val ANCHOR_FRACTION = 0.30f

/** Blur per langkah jarak dari baris aktif (dp), batasnya, dan jeda sebelum daftar kembali mengikuti lagu. */
private const val BLUR_STEP_DP = 0.9f
private const val BLUR_MAX_DP = 0f

private const val BROWSE_RESUME_MS = 2500L

/** true saat pemutar penuh menyembunyikan kontrolnya (lirik dibiarkan). */
val LocalLyricsImmersive = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Diisi pemutar penuh: true selama scrim dropdown sumber lirik terlihat (terbuka atau sedang memudar). Pemutar melepas
 * `clipToBounds` pada area sampul/lirik saat itu, supaya redup scrim menyatu ke tepi layar, bukan terpotong jadi kotak.
 */
val LocalLyricsScrimActive = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?> { null }

/**
 * Layar lirik (Fase 23.5, PAR-LYR-*), padanan `LyricsPanel.tsx`. Keadaan (memuat/galat/kosong/instrumental/polos/
 * berwaktu), sorotan baris, mode exact/scaled/estimated, selaras manual, dan sapuan kata datang dari `domain/lyrics`
 * + `playerui/LyricsScreenLogic`; di sini hanya terjemahan ke Compose. Sapuan kata mewarnai per HURUF dengan tepi lembut
 * (`KaraokeText`, sama dengan kartu mini dan `KaraokeWords` legacy): digambar tiap frame dari posisi audio HIDUP
 * (`PlaybackHost.livePositionSeconds`), kata yang sedang disorot membesar + terangkat, dengan glow yang mengikuti sapuan.
 */
@Composable
fun MvLyricsPanel(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track,
    modifier: Modifier = Modifier,
) {
    val state by remember(track.id) { lyrics.state(track) }.collectAsState(initial = LyricsState.Loading)
    val translatedByTrack by lyrics.translatedLines.collectAsState()
    val displayState = remember(state, translatedByTrack, track.id) {
        val translated = translatedByTrack[track.id.value]
        val ready = state as? LyricsState.Ready
        val synced = ready?.result as? LyricsResult.Synced
        if (translated != null && synced != null) LyricsState.Ready(synced.copy(lines = translated)) else state
    }
    val pin by produceState<LyricSourceId?>(null, track.id) {
        value = lyrics.pin(track)
        lyrics.settings.changes.collect { value = lyrics.pin(track) }
    }
    // "Translate this whole session": lagu yang diputar diterjemahkan otomatis begitu liriknya siap, memakai pilihan
    // terakhir di sheet terjemahan. Dijalankan ulang saat lagu atau pilihan berubah; "Show original" tidak memicunya lagi.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(appContext) { LyricsTranslationPreferences.load(appContext) }
    val tOptions by LyricsTranslationPreferences.options.collectAsState()
    val timedReady = (state as? LyricsState.Ready)?.result is LyricsResult.Synced
    LaunchedEffect(track.id, timedReady, tOptions.wholeSession, tOptions.sourceLanguage, tOptions.targetLanguage, tOptions.mode, tOptions.config) {
        if (!tOptions.wholeSession || !timedReady) return@LaunchedEffect
        val signature = LyricsHost.translationSignature(tOptions.sourceLanguage, tOptions.targetLanguage, tOptions.mode, tOptions.config)
        if (lyrics.translatedSignature(track) != signature) {
            lyrics.startTranslation(track, tOptions.sourceLanguage, tOptions.targetLanguage, tOptions.mode, tOptions.config)
        }
    }
    val playing = host.snapshot.collectAsState().value.state.status == PlaybackStatus.Playing
    // Pill sumber hanya muncul setelah diminta lewat menu titik tiga "Lyrics source"; tombol Close di bawahnya menyembunyikannya lagi.
    var sourceShown by remember { mutableStateOf(false) }
    val reserve by androidx.compose.animation.core.animateDpAsState(
        if (sourceShown) SOURCE_PILL_RESERVE else 0.dp,
        androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 380f),
        label = "sourceReserve",
    )
    Box(modifier.fillMaxSize()) {
        // Pegas 0,9 sedikit membal: saat menutup `reserve` melewati 0 ke negatif, dan padding negatif melempar IllegalArgumentException.
        Box(Modifier.fillMaxSize().padding(top = reserve.coerceAtLeast(0.dp))) {
            Body(host, lyrics, track, displayState, pin, playing)
        }
        LyricsSourcePicker(
            lyrics = lyrics,
            track = track,
            state = displayState,
            pin = pin,
            shown = sourceShown,
            onShownChange = { sourceShown = it },
        )
    }
}

internal val SOURCE_FOUND = androidx.compose.ui.graphics.Color(0xFF4CD964)
internal val SOURCE_MISSING = androidx.compose.ui.graphics.Color(0xFFFF5A5F)

internal class SourceOption(val id: LyricSourceId, val label: String, val hint: String)

@Composable
internal fun sourceOptions(): List<SourceOption> =
    listOf(
        SourceOption(LyricSourceId.YtMusic, stringResource(R.string.lyric_src_yt), stringResource(R.string.lyric_src_yt_hint)),
        // Setiap provider kata punya barisnya sendiri, urutan sama dengan urutan bawaan pencarian (LyricSourceOrder.Default).
        SourceOption(LyricSourceId.LyricsPlus, "LyricsPlus", stringResource(R.string.lyric_src_lyricsplus_hint)),
        SourceOption(LyricSourceId.BetterLyrics, "BetterLyrics", stringResource(R.string.lyric_src_betterlyrics_hint)),
        SourceOption(LyricSourceId.LrcRed, "lrc.red", stringResource(R.string.lyric_src_lrcred_hint)),
        SourceOption(LyricSourceId.SimpMusic, "SimpMusic", stringResource(R.string.lyric_src_simpmusic_hint)),
        SourceOption(LyricSourceId.Kugou, "Kugou", stringResource(R.string.lyric_src_kugou_hint)),
        SourceOption(LyricSourceId.Unison, "Unison", stringResource(R.string.lyric_src_unison_hint)),
        SourceOption(LyricSourceId.QqMusic, "QQ Music", stringResource(R.string.lyric_src_qqmusic_hint)),
        SourceOption(LyricSourceId.Lrclib, "LRCLIB", stringResource(R.string.lyric_src_lrclib_hint)),
        SourceOption(LyricSourceId.Netease, "NetEase", stringResource(R.string.lyric_src_netease_hint)),
        SourceOption(LyricSourceId.Ovh, "lyrics.ovh", stringResource(R.string.lyric_src_ovh_hint)),
        SourceOption(LyricSourceId.YtSubtitle, stringResource(R.string.lyric_src_ytsubtitle), stringResource(R.string.lyric_src_ytsubtitle_hint)),
        SourceOption(LyricSourceId.YtAutoCaption, stringResource(R.string.lyric_src_ytauto), stringResource(R.string.lyric_src_ytauto_hint)),
        // Pilihan lama "semua provider kata": hanya ikut tampil di sheet bila lagu ini masih memakainya.
        SourceOption(LyricSourceId.Word, stringResource(R.string.lyric_src_word), stringResource(R.string.lyric_src_word_hint)),
    )

/** Aksi menu titik tiga: menutup menu lalu membuka dropdown sumber di pill atas layar lirik. */
@Composable
fun LyricsSourceMenuAction(
    lyrics: LyricsHost,
    track: Track,
) {
    val overlays = LocalMvOverlays.current
    MvSheetAction(
        label = stringResource(R.string.lyric_source_title),
        icon = PlayerIcons.Layers,
        onClick = {
            // Tunggu menu induk selesai menutup, baru minta pill membuka dropdown.
            overlays.dismissTop { LyricsSourceUi.requestOpen() }
        },
    )
}

@Composable
private fun Message(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) { content() }
}

@Composable
private fun Body(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track,
    state: LyricsState,
    pin: LyricSourceId?,
    playing: Boolean,
) {
    val c = MvTheme.colors
    val msg = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center)
    when (state) {
        LyricsState.Idle, LyricsState.Loading ->
            Message {
                MvSpinner(color = c.inkMuted, size = 24.dp)
                BasicText(stringResource(R.string.lyric_loading), style = msg)
            }
        is LyricsState.Error ->
            Message {
                BasicText(
                    stringResource(if (state.offline) R.string.lyric_error_offline else R.string.lyric_error),
                    style = msg,
                )
                MvButton(stringResource(R.string.action_retry), lyrics::retry, variant = MvButtonVariant.Secondary, minHeight = 40.dp) // legacy h-10
            }
        is LyricsState.Ready ->
            when (val r = state.result) {
                LyricsResult.None ->
                    Message {
                        val pinned = pin
                        BasicText(
                            if (pinned != null) {
                                stringResource(R.string.lyric_none_in_source, sourceOptions().first { it.id == pinned }.label)
                            } else {
                                stringResource(R.string.lyric_none)
                            },
                            style = msg,
                        )
                    }
                LyricsResult.Instrumental -> Message { BasicText(stringResource(R.string.lyric_instrumental), style = msg) }
                is LyricsResult.Plain -> PlainLyrics(host, r, playing)
                is LyricsResult.Synced -> SyncedLyrics(host, lyrics, track, r, playing)
            }
    }
}

// Ukuran lirik sama dengan Mochy: `LyricsFontSize` 32 sp, `LyricsLineHeight` 40 sp, `BackingVocalFontSize` 21 sp, `BackingVocalLineHeight` 26 sp.
private const val LYRIC_MAIN_SP = 32f
private const val LYRIC_MAIN_LINE_SP = 40f
private const val LYRIC_BACKING_SP = 21f
private const val LYRIC_BACKING_LINE_SP = 26f

@Composable
private fun PlainLyrics(
    host: PlaybackHost,
    result: LyricsResult.Plain,
    playing: Boolean,
) {
    val position by remember { positionFlow(host) }.collectAsState(initial = 0.0)
    val duration by remember { durationFlow(host) }.collectAsState(initial = null)
    val lines = remember(result) { result.lines.map { LyricLine(time = 0.0, text = it) } }
    val active = estimateActive(result.lines, position, duration)
    LineList(
        lines = lines,
        active = active,
        header = { Header(stringResource(R.string.lyric_estimate_note)) },
        credit = null,
        timing = LyricTiming(TimingMode.Estimated, 1.0),
        playing = playing,
        nowLyric = { position },
        onSeek = null,
        onCalibrate = null,
    )
}

@Composable
private fun SyncedLyrics(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track,
    result: LyricsResult.Synced,
    playing: Boolean,
) {
    val key = remember(track.id) { lyrics.settings.offsetKey(track) }
    val offsetFlow = remember(key) { lyrics.settings.offsetFlow(key) }
    val offset by offsetFlow.collectAsState(initial = 0.0)
    val frame by remember(result, key) {
        lyricSyncFlow(result, positionFlow(host), durationFlow(host), offsetFlow)
    }.collectAsState(initial = null)
    val f = frame ?: LyricFrame(
        com.musicverse.shared.domain.lyrics.LyricVersion(result.lines, result.duration),
        timingFor(null, result.duration),
        -1,
    )
    val scope = rememberCoroutineScope()
    // Diagnostik: mode waktu yang dipakai tiap lagu (Exact = apa adanya, Scaled = diskalakan rasio durasi). Bila lirik
    // telat/maju makin jauh seiring lagu, cari baris ini di logcat (tag MvLyrics) dan lihat mode + rasionya.
    LaunchedEffect(f.timing, result.source) {
        android.util.Log.i(
            "MvLyrics",
            "timing: sumber=${result.source} mode=${f.timing.mode} rasio=${"%.3f".format(f.timing.ratio)} " +
                "durasiAudio=${host.state.durationSeconds} durasiLirik=${f.version.duration}",
        )
    }
    // Diagnostik: baris aktif tepat di baris TERAKHIR dalam 15 detik pertama hampir pasti data waktu / durasi yang salah.
    LaunchedEffect(f.activeLine, f.timing.mode) {
        val n = f.version.lines.size
        val pos = host.livePositionSeconds()
        if (n > 5 && f.activeLine == n - 1 && pos < 15.0) {
            android.util.Log.w(
                "MvLyrics",
                "baris aktif = terakhir di detik ${"%.1f".format(pos)}: sumber=${result.source} mode=${f.timing.mode} " +
                    "durasiAudio=${host.state.durationSeconds} durasiLirik=${f.version.duration} " +
                    "waktuBaris=${f.version.lines.first().time}..${f.version.lines.last().time} baris=$n",
            )
        }
    }
    // Jam halus: waktu sapuan dimajukan per frame dan ditarik pelan ke posisi pemain (tanpa undak/patah).
    val clock = remember(host) { smoothLyricClock(host) }
    val audioDuration = host.state.durationSeconds
    val seekable = audioDuration != null && audioDuration > 0.0
    val timing = f.timing
    val header = lyricHeader(timing, audioDuration, f.version.duration)
    LineList(
        lines = f.version.lines,
        active = f.activeLine,
        header = {
            // Petunjuk "Lirik tidak pas?" dan kontrol Lambat/Pas/Cepat sengaja dihapus; hanya catatan mode
            // Estimated/Scaled (info penting soal waktu lirik) yang tetap tampil.
            when (header) {
                is LyricHeader.Estimated -> Header(stringResource(R.string.lyric_note_estimated, header.audioSeconds, header.lyricSeconds))
                is LyricHeader.Scaled -> Header(stringResource(R.string.lyric_note_scaled))
                else -> Unit
            }
        },
        credit = lyricCredit(result.source, result.wordSynced, result.attribution),
        timing = timing,
        playing = playing,
        // Sapuan dibaca tiap frame dari posisi hidup (+ LEAD_S seperti `KaraokeWords` legacy dan kartu mini).
        nowLyric = { lyricTime(clock.read(), timing) + offset + LEAD_S },
        onSeek = { t ->
            lyricSeekSeconds(t, offset, timing, seekable)?.let { host.dispatch(UserAction.Seek(it)) }
        },
        // Tekan-lama baris dulu menyimpan offset diam-diam (tanpa UI untuk meresetnya): dimatikan.
        onCalibrate = null,
        seekEnabled = seekable && timing.mode != TimingMode.Estimated,
    )
}

@Composable
private fun Header(text: String) {
    BasicText(
        text,
        style = MvTheme.type.micro.copy(color = MvTheme.colors.inkFaint, textAlign = TextAlign.Start), // legacy text-[11px] leading-snug
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    )
}

@Composable
private fun OffsetControls(
    offset: Double,
    onNudge: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val c = MvTheme.colors
    val label = offsetLabel(offset)
    val labelText =
        if (label.zero) {
            stringResource(R.string.lyric_offset_zero)
        } else {
            stringResource(if (label.positive) R.string.lyric_offset_plus else R.string.lyric_offset_minus, tenthsText(label.tenths))
        }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = "" },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), // legacy gap-x-3
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(CircleShape).background(c.raised.copy(alpha = 0.7f)).padding(2.dp), // legacy rounded-full bg-raised/70 p-0.5
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NudgeButton(stringResource(R.string.lyric_slower)) { onNudge(-1) }
            BasicText(
                labelText,
                style = MvTheme.type.tabular.copy(fontSize = 11.sp, lineHeight = 15.sp, color = c.inkMuted, textAlign = TextAlign.Center), // legacy text-[11px]
                modifier = Modifier.widthIn(min = 60.dp), // legacy min-w-[3.75rem]
            )
            NudgeButton(stringResource(R.string.lyric_faster)) { onNudge(1) }
        }
        if (!label.zero) {
            BasicText(
                stringResource(R.string.lyric_reset),
                style = MvTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, color = c.accent, textDecoration = TextDecoration.Underline),
                modifier = Modifier.combinedClickable(onClick = onReset),
            )
        }
    }
}

/** Legacy `nudgeBtn`: `h-8 min-w-[4.75rem] rounded-full px-3 text-xs font-semibold`. */
@Composable
private fun NudgeButton(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = 32.dp)
            .widthIn(min = 76.dp)
            .clip(CircleShape)
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = MvTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, color = MvTheme.colors.ink))
    }
}

/** Dua baris duet dianggap satu pasangan bila vokalnya tumpang tindih dan identitas penyanyinya berbeda. */
private fun isConcurrentDuetPair(first: LyricLine, second: LyricLine): Boolean {
    val firstAgent = first.agent?.takeIf(String::isNotBlank) ?: return false
    val secondAgent = second.agent?.takeIf(String::isNotBlank) ?: return false
    if (firstAgent == secondAgent) return false
    val firstEnd = first.end ?: first.time + 2.0
    val secondEnd = second.end ?: second.time + 2.0
    return first.time < secondEnd && second.time < firstEnd
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineList(
    lines: List<LyricLine>,
    active: Int,
    header: @Composable () -> Unit,
    credit: com.musicverse.shared.playerui.LyricCredit?,
    timing: LyricTiming,
    playing: Boolean,
    nowLyric: () -> Double,
    onSeek: ((Double) -> Unit)?,
    onCalibrate: ((Double) -> Unit)?,
    seekEnabled: Boolean = false,
) {
    val c = MvTheme.colors
    val parent = lyricParentIndex(lines, active)
    val anchor = lyricAnchorIndex(lines, active)
    val japanese = remember(lines) { lines.any { hasKana(it.text) } }
    val listState = rememberLazyListState()
    val reduce = MvTheme.motion.reduce
    // Pengguna sedang (atau baru saja) menggulir sendiri: blur dimatikan supaya terbaca dan gulir otomatis ditahan.
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) {
            browsing = true
        } else if (browsing) {
            delay(BROWSE_RESUME_MS)
            browsing = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        var firstScroll by remember { mutableStateOf(true) }
        val stagger = remember(lines) { LyricStagger(lines.size + 2) }
        LaunchedEffect(stagger) { stagger.run() }

        // Selisih (px) antara sisi ATAS item [target] dan posisi jangkar di layar, dari tata letak NYATA; null bila
        // item di luar layar. Posisi layar sebuah item = offset - viewportStartOffset (contentPadding sudah termasuk).
        fun distanceTo(target: Int): Float? {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return null
            return item.offset - info.viewportStartOffset - heightPx * ANCHOR_FRACTION
        }

        // Baris jangkar naik ke posisi jangkar tiap baris aktif berganti; item 0 = kepala catatan. Padanan
        // `scrollTo({ behavior: 'smooth' })` legacy: satu kurva mulus; gulir yang belum selesai dibatalkan dan yang baru
        // menyambung dari posisi sekarang. Selama pengguna menggulir sendiri, gulir otomatis ditahan; begitu selesai
        // (`browsing` kembali false) efek ini berjalan lagi dan daftar kembali ke baris aktif.
        LaunchedEffect(anchor, lines, browsing) {
            if (anchor < 0 || browsing) return@LaunchedEffect
            val target = anchor + 1
            val animated = !(reduce || firstScroll)
            firstScroll = false
            var d = distanceTo(target)
            if (d == null) {
                // Baris di luar layar (lompat jauh): taruh dekat dulu, lalu ukur ulang.
                listState.scrollToItem(target)
                d = distanceTo(target) ?: return@LaunchedEffect
                listState.scrollBy(d)
                return@LaunchedEffect
            }
            if (!animated || kotlin.math.abs(d) < 1f) {
                listState.scrollBy(d)
            } else {
                stagger.anchor = target
                // Lewat scroll { } (bukan dispatchRawDelta): memegang mutex gulir, jadi gulir baru / sentuhan pengguna
                // membatalkan yang lama dengan bersih, dan hanya jarak yang BENAR-BENAR terpakai yang dihitung.
                listState.scroll {
                    var previous = 0f
                    animate(0f, d, animationSpec = tween(LYRIC_SCROLL_MS, easing = LyricScrollEasing)) { value, _ ->
                        val consumed = scrollBy(value - previous)
                        previous += consumed
                        if (consumed != 0f) {
                            listState.layoutInfo.visibleItemsInfo.forEach {
                                if (it.index > target) stagger.holdBack(it.index, consumed)
                            }
                        }
                    }
                }
            }
        }
        // Tinggi daftar berubah (masuk/keluar lirik layar penuh, ~500 ms): baris aktif dijaga di posisi jangkar tiap
        // frame, tanpa animasi (legacy `ResizeObserver` -> `centerAnchor('auto')`).
        LaunchedEffect(heightPx) {
            if (anchor < 0 || firstScroll || browsing) return@LaunchedEffect
            val d = distanceTo(anchor + 1) ?: return@LaunchedEffect
            if (kotlin.math.abs(d) >= 1f) listState.scrollBy(d)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().fadeEdges(),
            // Atas sebesar jarak jangkar, bawah sisanya: baris pertama dan terakhir pun bisa naik ke jangkar.
            contentPadding =
                PaddingValues(
                    // Jarak samping sudah diberi pemutar penuh, jadi lirik sejajar dengan judul lagu.
                    start = 0.dp,
                    end = 0.dp,
                    top = maxHeight * ANCHOR_FRACTION,
                    bottom = maxHeight * (1f - ANCHOR_FRACTION),
                ),
        ) {
            item {
                Column(Modifier.padding(top = 36.dp, bottom = 12.dp)) {
                    header()
                    // Intro panjang tanpa vokal: titik hitung mundur sebelum baris pertama.
                    val firstTime = lines.firstOrNull()?.time ?: 0.0
                    if (active < 0 && timing.mode != TimingMode.Estimated && firstTime >= LYRIC_GAP_MIN_S) {
                        LyricInterludeDots(0.0, firstTime, nowLyric, c.ink)
                    }
                }
            }
            itemsIndexed(lines, key = { i, _ -> i }, contentType = { _, _ -> "lyric-line" }) { i, line ->
                val st = lyricRowState(i, active, parent)
                // Makin jauh dari baris aktif makin kabur; baris aktif (dan induknya) tajam.
                val distance = if (st == LyricRowState.Active || browsing) 0 else kotlin.math.abs(i - anchor).coerceAtLeast(1)
                // Jeda instrumen sesudah baris ini (hanya bila akhir barisnya diketahui).
                val sungEnd = line.end ?: line.words.lastOrNull()?.end
                val nextTime = lines.getOrNull(i + 1)?.time
                val gap = sungEnd != null && nextTime != null && nextTime - sungEnd >= LYRIC_GAP_MIN_S
                var inGap by remember(line) { mutableStateOf(false) }
                LaunchedEffect(line, gap, i == anchor, playing) {
                    if (!gap || i != anchor) {
                        inGap = false
                        return@LaunchedEffect
                    }
                    while (true) {
                        inGap = nowLyric() >= sungEnd!!
                        delay(100)
                    }
                }
                Column(Modifier.graphicsLayer { translationY = stagger.offsetOf(i + 1) }) {
                    val pairedWithPrevious = i > 0 && isConcurrentDuetPair(lines[i - 1], line)
                    val pairedWithNext = i < lines.lastIndex && isConcurrentDuetPair(line, lines[i + 1])
                    val groupedTranslations = when {
                        pairedWithPrevious -> listOfNotNull(lines[i - 1].translation, line.translation)
                        pairedWithNext -> emptyList()
                        else -> listOfNotNull(line.translation)
                    }
                    LyricRow(
                        line = line,
                        translationTexts = groupedTranslations,
                        restScale =
                            when {
                                reduce || browsing || st == LyricRowState.Active -> 1f
                                st == LyricRowState.Past -> 0.88f
                                i == anchor + 1 -> 0.93f
                                else -> 0.9f
                            },
                        state = st,
                        distance = distance,
                        sweep = st == LyricRowState.Active && lyricSweepAllowed(line, timing),
                        romanSweep = st == LyricRowState.Active && lyricRomanSweepAllowed(line, timing),
                        playing = playing,
                        nowLyric = nowLyric,
                        onClick = if (seekEnabled && onSeek != null) ({ onSeek(line.time) }) else null,
                        onLongClick = if (onCalibrate != null) ({ onCalibrate(line.time) }) else null,
                    )
                    AnimatedVisibility(visible = inGap) {
                        LyricInterludeDots(sungEnd ?: 0.0, nextTime ?: 1.0, nowLyric, c.ink)
                    }
                }
            }
            item {
                LyricCreditFooter(
                    credit = credit,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { translationY = stagger.offsetOf(lines.size + 1) }.padding(top = 24.dp),
                )
            }
        }
    }
}

/** Tepi atas dan bawah daftar memudar halus ke transparan (lirik menghilang pelan di balik header/pemutar). */
private fun Modifier.fadeEdges(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }

/** Kredit sumber; bagian yang punya tautan digarisbawahi dan bisa diketuk. Dipakai juga oleh mode ambient. */
@Composable
internal fun LyricCreditFooter(
    credit: com.musicverse.shared.playerui.LyricCredit?,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
) {
    val uri = LocalUriHandler.current
    val style = MvTheme.type.micro.copy(color = MvTheme.colors.inkFaint, textAlign = textAlign) // legacy text-[11px]

    @Composable
    fun Part(
        text: String,
        url: String?,
    ) {
        BasicText(
            text,
            style = if (url == null) style else style.copy(textDecoration = TextDecoration.Underline),
            modifier =
                if (url == null) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(url) } }.padding(vertical = 6.dp)
                },
        )
    }

    Column(modifier) {
        val attribution = credit?.attribution
        Part(credit?.let { creditText(it) } ?: stringResource(R.string.lyric_credit_default), attribution?.songUrl)
        attribution?.submitterName?.let { Part(stringResource(R.string.lyric_credit_submitter, it), attribution.submitterUrl) }
    }
}

@Composable
private fun creditText(c: com.musicverse.shared.playerui.LyricCredit): String {
    val name =
        when (c.origin) {
            LyricOrigin.LyricsPlus -> "LyricsPlus"
            LyricOrigin.BetterLyrics -> "BetterLyrics"
            LyricOrigin.SimpMusic -> "SimpMusic"
            LyricOrigin.Kugou -> "Kugou"
            LyricOrigin.Unison -> "Unison"
            LyricOrigin.QqMusic -> "QQ Music"
            LyricOrigin.LrcRed -> "lrc.red"
            LyricOrigin.YtSubtitle -> "Subtitle YouTube"
            LyricOrigin.YtAutoCaption -> "Teks otomatis YouTube"
            LyricOrigin.YtMusic -> "YouTube Music"
            LyricOrigin.Lrclib -> "LRCLIB"
            LyricOrigin.Netease -> "NetEase"
            LyricOrigin.Ovh -> "lyrics.ovh"
            LyricOrigin.Embedded -> stringResource(R.string.lyric_source_embedded)
        }
    return stringResource(if (c.perWord && c.origin != LyricOrigin.Unison) R.string.lyric_credit_word else R.string.lyric_credit, name)
}

/** `v1` kiri, `v2` kanan, `v1000` (bersama) dan vokal latar di tengah; selain itu kiri. */
private fun lyricLineAlign(line: LyricLine): TextAlign =
    when {
        line.background -> TextAlign.Center
        line.agent.equals("v2", ignoreCase = true) -> TextAlign.End
        line.agent.equals("v1000", ignoreCase = true) -> TextAlign.Center
        else -> TextAlign.Start
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricRow(
    line: LyricLine,
    translationTexts: List<String>,
    restScale: Float,
    state: LyricRowState,
    distance: Int,
    sweep: Boolean,
    romanSweep: Boolean,
    playing: Boolean,
    nowLyric: () -> Double,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { LyricsTranslationPreferences.load(context) }
    val scriptOptions by LyricsTranslationPreferences.options.collectAsState()
    val c = MvTheme.colors
    val bg = line.background
    val active = state == LyricRowState.Active
    // Gaya Apple Music: baris aktif pekat, semua baris lain abu-abu yang sama (juga kata yang belum tersapu).
    val rest =
        when (state) {
            LyricRowState.Active -> if (bg) c.ink.copy(alpha = 0.8f) else c.ink
            LyricRowState.Past, LyricRowState.Next -> c.ink.copy(alpha = if (bg) 0.3f else 0.45f)
        }
    val ms = if (MvTheme.motion.reduce) 0 else 300
    val ease = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    val restAnim by androidx.compose.animation.animateColorAsState(rest, tween(ms, easing = ease), label = "lyricColor")
    val blurTarget = if (MvTheme.motion.reduce) 0.dp else (BLUR_STEP_DP * distance).coerceAtMost(BLUR_MAX_DP).dp
    val blur = animateDpAsState(blurTarget, if (ms == 0) snap() else spring(dampingRatio = 1f, stiffness = 420f), label = "lyricBlur")
    // Ukuran huruf tata letak sama untuk aktif dan tidak, supaya titik lipatan baris tidak berubah saat di-zoom;
    // baris yang tidak aktif hanya dikecilkan secara visual (setara 28 sp).
    val textScale = 1f
    val scale = animateFloatAsState(restScale * textScale, if (ms == 0) snap() else spring(dampingRatio = 0.9f, stiffness = 300f), label = "lyricScale")
    // Baris aktif dibuat lebih dominan seperti referensi layar lirik; baris sekitar tetap cukup besar untuk konteks.
    // Ukuran disamakan dengan Mochy (LyricsGlowLine): baris utama 32 sp / tinggi baris 40 sp, vokal latar 21 sp / 26 sp.
    val size = if (bg) LYRIC_BACKING_SP.sp else LYRIC_MAIN_SP.sp
    val lineHeightSp = if (bg) LYRIC_BACKING_LINE_SP.sp else LYRIC_MAIN_LINE_SP.sp
    val weight = if (bg) FontWeight.SemiBold else FontWeight.Bold
    // Penempatan per vokal seperti Mochy.
    val align = lyricLineAlign(line)
    val mainStyle = MvTheme.type.body.copy(fontSize = size, lineHeight = lineHeightSp, fontWeight = weight, textAlign = align)
    val romanStyle = MvTheme.type.body.copy(color = c.ink.copy(alpha = 0.55f), lineHeight = 1.375.em, textAlign = align)
    Column(
        Modifier
            .fillMaxWidth()
            // Blur dibaca di fase layer (bukan komposisi), jadi animasinya tidak menyusun ulang baris. Hanya API 31+.
            .graphicsLayer {
                val px = blur.value.toPx()
                // Membesar dari sisi tempat baris menempel, jadi tepinya tidak bergeser.
                val pivot =
                    when (align) {
                        TextAlign.End -> 1f
                        TextAlign.Center -> 0.5f
                        else -> 0f
                    }
                transformOrigin = TransformOrigin(pivot, 0.5f)
                scaleX = scale.value
                scaleY = scale.value
                renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && px > 0.1f && com.musicverse.app.designsystem.MvPerf.blurOn) BlurEffect(px, px, TileMode.Decal) else null
            }
            .let { m ->
                if (onClick != null || onLongClick != null) m.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick) else m
            }
            .padding(horizontal = 4.dp, vertical = if (bg) 4.dp else 9.6.dp)
            .semantics { if (active) contentDescription = line.text },
    ) {
        var textLayout by remember(line) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        // Romaji otomatis (kuromoji) di bawah tiap kata untuk baris Jepang yang sumbernya tidak membawa romanisasi;
        // ikut sakelar "Show Romanization". Romanisasi dari sumber lirik tetap diutamakan (digambar di bawah).
        val autoRomaji = !bg && scriptOptions.showRomanization && line.transliteration.isNullOrEmpty() && remember(line) { hasKana(line.text) }
        // Tiap baris (juga lipatan) diberi ruang untuk romaji, supaya tidak menimpa huruf Jepang di bawahnya.
        val textStyle = if (autoRomaji) mainStyle.copy(lineHeight = 1.85.em) else mainStyle
        val romajiMod = rememberRomajiModifier(autoRomaji, textLayout, c.ink.copy(alpha = 0.55f))
        if (sweep) {
            // Sapuan halus per frame (lihat KaraokeText): kata yang belum tersapu abu-abu, yang sudah pekat.
            KaraokeText(
                words = line.words,
                now = nowLyric,
                playing = playing,
                style = textStyle,
                onTextLayout = { textLayout = it },
                rest = c.ink.copy(alpha = if (bg) 0.3f else 0.45f),
                lit = c.ink,
                glow = c.accent,
                modifier = Modifier.fillMaxWidth().then(romajiMod),
            )
        } else {
            BasicText(AnnotatedString(lyricDisplayText(line.text)), style = textStyle.copy(color = restAnim), modifier = Modifier.fillMaxWidth().then(romajiMod), onTextLayout = { textLayout = it })
        }
        if (!bg) {
            val roman = line.transliteration?.takeIf { it.isNotEmpty() } ?: remember(line.text) { LyricRomanizer.romanize(line.text) }
            if (scriptOptions.showRomanization && !roman.isNullOrEmpty()) {
                if (romanSweep) {
                    KaraokeText(
                        words = line.transliterationWords,
                        now = nowLyric,
                        playing = playing,
                        style = romanStyle,
                        rest = c.ink.copy(alpha = 0.3f),
                        lit = c.ink,
                        glow = c.accent,
                        emphasis = false,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                } else {
                    BasicText(AnnotatedString(roman), style = romanStyle, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
                }
            }
            if (scriptOptions.enabled) {
                translationTexts.filter(String::isNotBlank).forEach { translated ->
                    BasicText(
                        translated,
                        style = MvTheme.type.body.copy(color = c.ink.copy(alpha = 0.55f), lineHeight = 1.375.em, textAlign = align),
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
