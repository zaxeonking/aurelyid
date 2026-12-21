package com.musicverse.app.ui.player

import com.musicverse.shared.playerui.lyricCredit
import com.musicverse.shared.playerui.LyricCredit
import com.musicverse.shared.domain.lyrics.LyricOrigin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.app.playback.LyricsHost
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.domain.lyrics.LEAD_S
import com.musicverse.shared.domain.lyrics.LyricFrame
import com.musicverse.shared.domain.lyrics.LyricTiming
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.LyricsState
import com.musicverse.shared.domain.lyrics.TimingMode
import com.musicverse.shared.domain.lyrics.estimateActive
import com.musicverse.shared.domain.lyrics.lyricSyncFlow
import com.musicverse.shared.domain.lyrics.lyricTime
import com.musicverse.shared.domain.lyrics.wordsFor
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.playerui.lyricDisplayText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Selang baca posisi untuk baris lirik mini. Dibaca dari posisi HIDUP pemain (bukan tick mesin 250 ms), tiap 33 ms supaya baris berganti lebih responsif tanpa polling per frame. */
private const val MINI_POSITION_TICK_MS = 33L

/** Baris tanpa teks / belum ada baris aktif (intro): tanda nada, sama dengan layar lirik. */
internal const val NO_LINE = "♪"

/**
 * Isi strip lirik kartu mini (padanan `LyricLine.tsx` legacy). Dua bentuk:
 * - [Text]: satu baris teks biasa. Bila lebih lebar dari strip, menggulir ke samping (berhenti sebentar tiap gulir).
 * - [Words]: baris berwaktu dengan sorotan menyapu per kata (per huruf, tepi lembut). Bila lebih lebar dari strip,
 *   digeser supaya kata yang sedang dinyanyikan tetap di tengah.
 */
@Immutable
sealed interface MiniLyric {
    /** Terisi hanya untuk sumber yang mewajibkan kredit di tiap tampilan lirik (Unison). */
    val credit: LyricCredit?

    /** [dim] true = keterangan/placeholder (mencari, tidak ada, intro), warna redup. */
    data class Text(
        val text: String,
        val dim: Boolean = false,
        override val credit: LyricCredit? = null,
    ) : MiniLyric

    /**
     * [words] = kata baris aktif (waktu ASLI dari sumber, atau perkiraan dari panjang kata untuk LRC biasa).
     * [now] = waktu lirik saat ini (detik; sudah termasuk penyelarasan manual dan [LEAD_S]), dibaca tiap FRAME oleh
     * strip (`KaraokeText`), bukan lewat komposisi.
     */
    data class Words(
        val words: List<LyricWord>,
        val now: () -> Double,
        override val credit: LyricCredit? = null,
    ) : MiniLyric
}

/**
 * Isi baris lirik untuk mini player. SELALU bernilai (tidak pernah null) selama mini player tampil, supaya baris
 * lirik di kartu selalu ada dan tinggi kartu tidak melompat: baris aktif (dengan sorotan per kata bila berwaktu),
 * kalau tidak keterangan singkat (mencari / tidak ditemukan / instrumental / galat), dan tanda nada saat intro.
 *
 * Memakai sumber yang sama dengan layar lirik ([LyricsHost.state], `lyricSyncFlow`, penyelarasan manual per lagu),
 * sehingga baris di sini selalu sama dengan yang tersorot di pemutar penuh. Hanya mengeluarkan nilai saat baris
 * berganti, jadi kartu tidak dikomposisi ulang tiap pembacaan posisi. [enabled] false (mini player tidak tampil)
 * menghentikan pembacaan posisi dan pemuatan lirik.
 */
@Composable
fun rememberMiniLyricLine(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track?,
    enabled: Boolean,
): MiniLyric = rememberMiniLyricState(host, lyrics, track, enabled).value

/**
 * Sama seperti [rememberMiniLyricLine] tetapi mengembalikan [State]: baris lirik berganti tiap beberapa detik, dan membaca
 * nilainya di akar aplikasi menyusun ulang seluruh shell. Baca `.value` di komposable daun (mini player / pemutar penuh).
 */
@Composable
fun rememberMiniLyricState(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track?,
    enabled: Boolean,
): State<MiniLyric> {
    val texts =
        MiniLyricTexts(
            loading = stringResource(R.string.lyric_loading),
            none = stringResource(R.string.lyric_none),
            instrumental = stringResource(R.string.lyric_instrumental),
            error = stringResource(R.string.lyric_error),
            offline = stringResource(R.string.lyric_error_offline),
        )
    val idle = MiniLyric.Text(NO_LINE, dim = true)
    return remember(track?.id, enabled, texts) {
        if (enabled && track != null) miniLyricFlow(host, lyrics, track, texts) else flowOf(idle)
    }.collectAsState(initial = if (enabled && track != null) MiniLyric.Text(texts.loading, dim = true) else idle)
}

/** Keterangan pengganti baris lirik (sudah diterjemahkan), dibaca di komposisi lalu dipakai aliran. */
internal data class MiniLyricTexts(
    val loading: String,
    val none: String,
    val instrumental: String,
    val error: String,
    val offline: String,
)

/** Jam sapuan: waktu lirik = posisi audio (diskalakan bila mode Scaled) + penyelarasan + [LEAD_S], seperti `KaraokeWords`. */
internal class SweepClock(
    host: PlaybackHost,
) {
    var timing: LyricTiming = LyricTiming(TimingMode.Exact, 1.0)
    var offset: Double = 0.0
    private val smooth = smoothLyricClock(host)
    val now: () -> Double = { lyricTime(smooth.read(), timing) + offset + LEAD_S }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun miniLyricFlow(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track,
    texts: MiniLyricTexts,
): Flow<MiniLyric> =
    lyrics.state(track).flatMapLatest<LyricsState, MiniLyric> { state ->
        when (state) {
            LyricsState.Idle, LyricsState.Loading -> flowOf(MiniLyric.Text(texts.loading, dim = true))
            is LyricsState.Error -> flowOf(MiniLyric.Text(if (state.offline) texts.offline else texts.error, dim = true))
            is LyricsState.Ready ->
                when (val result = state.result) {
                    is LyricsResult.Synced ->
                        channelFlow<MiniLyric> {
                            val offsetFlow = lyrics.settings.offsetFlow(lyrics.settings.offsetKey(track))
                            val clock = SweepClock(host)
                            val credit =
                                lyricCredit(result.source, result.wordSynced, result.attribution)
                                    ?.takeIf { it.origin == LyricOrigin.Unison }
                            launch { offsetFlow.collect { clock.offset = it } }
                            lyricSyncFlow(result, positionFlow(host), durationFlow(host), offsetFlow).collect { frame ->
                                clock.timing = frame.timing
                                send(
                                    when (val line = syncedLine(frame, clock)) {
                                        is MiniLyric.Text -> line.copy(credit = credit)
                                        is MiniLyric.Words -> line.copy(credit = credit)
                                    },
                                )
                            }
                        }
                    is LyricsResult.Plain ->
                        combine(positionFlow(host), durationFlow(host)) { p, d -> estimateActive(result.lines, p, d) }
                            .map { index ->
                                val text = result.lines.getOrNull(index)?.let(::lyricDisplayText)
                                if (text.isNullOrEmpty()) MiniLyric.Text(NO_LINE, dim = true) else MiniLyric.Text(text)
                            }
                    LyricsResult.Instrumental -> flowOf(MiniLyric.Text(texts.instrumental, dim = true))
                    LyricsResult.None -> flowOf(MiniLyric.Text(texts.none, dim = true))
                }
        }
    }.distinctUntilChanged()

/**
 * Padanan `SyncedLine` legacy: tanpa baris aktif / baris kosong = tanda nada redup; mode Estimated (waktu baris tak
 * bisa dipercaya) = teks biasa tanpa sorotan kata; selain itu sapuan per kata, memakai waktu kata ASLI bila ada dan
 * perkiraan dari panjang kata bila tidak (`wordsFor`, batas atas = waktu baris berikutnya).
 */
internal fun syncedLine(
    frame: LyricFrame,
    clock: SweepClock,
): MiniLyric {
    val lines = frame.version.lines
    val line = lines.getOrNull(frame.activeLine)
    val text = line?.text?.trim().orEmpty()
    if (line == null || text.isEmpty()) return MiniLyric.Text(NO_LINE, dim = true)
    if (frame.timing.mode == TimingMode.Estimated) return MiniLyric.Text(lyricDisplayText(text))
    val nextTime = lines.drop(frame.activeLine + 1).firstOrNull { it.time > line.time }?.time
    val words = wordsFor(line.copy(text = text), nextTime).words
    return if (words.isEmpty()) MiniLyric.Text(lyricDisplayText(text)) else MiniLyric.Words(words, clock.now)
}

internal fun positionFlow(host: PlaybackHost): Flow<Double> =
    flow {
        while (true) {
            emit(host.livePositionSeconds())
            delay(MINI_POSITION_TICK_MS)
        }
    }

internal fun durationFlow(host: PlaybackHost): Flow<Double?> =
    flow {
        while (true) {
            emit(host.state.durationSeconds)
            delay(500)
        }
    }
