package id.my.aurely.app.ui.player

import id.my.aurely.shared.playerui.lyricCredit
import id.my.aurely.shared.playerui.LyricCredit
import id.my.aurely.shared.domain.lyrics.LyricOrigin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import id.my.aurely.app.R
import id.my.aurely.app.playback.LyricsHost
import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.shared.domain.lyrics.LEAD_S
import id.my.aurely.shared.domain.lyrics.LyricFrame
import id.my.aurely.shared.domain.lyrics.LyricTiming
import id.my.aurely.shared.domain.lyrics.LyricWord
import id.my.aurely.shared.domain.lyrics.LyricsResult
import id.my.aurely.shared.domain.lyrics.LyricsState
import id.my.aurely.shared.domain.lyrics.TimingMode
import id.my.aurely.shared.domain.lyrics.estimateActive
import id.my.aurely.shared.domain.lyrics.lyricSyncFlow
import id.my.aurely.shared.domain.lyrics.lyricTime
import id.my.aurely.shared.domain.lyrics.wordsFor
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.playerui.lyricDisplayText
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

private const val MINI_POSITION_TICK_MS = 33L

internal const val NO_LINE = "♪"

@Immutable
sealed interface MiniLyric {
    val credit: LyricCredit?

    data class Text(
        val text: String,
        val dim: Boolean = false,
        override val credit: LyricCredit? = null,
    ) : MiniLyric

    data class Words(
        val words: List<LyricWord>,
        val now: () -> Double,
        override val credit: LyricCredit? = null,
    ) : MiniLyric
}

@Composable
fun rememberMiniLyricLine(
    host: PlaybackHost,
    lyrics: LyricsHost,
    track: Track?,
    enabled: Boolean,
): MiniLyric = rememberMiniLyricState(host, lyrics, track, enabled).value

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

internal data class MiniLyricTexts(
    val loading: String,
    val none: String,
    val instrumental: String,
    val error: String,
    val offline: String,
)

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
