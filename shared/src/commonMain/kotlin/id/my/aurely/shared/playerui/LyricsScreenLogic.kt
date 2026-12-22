package id.my.aurely.shared.playerui

import id.my.aurely.shared.domain.lyrics.LyricAttribution
import id.my.aurely.shared.domain.lyrics.LyricLine
import id.my.aurely.shared.domain.lyrics.LyricOffset
import id.my.aurely.shared.domain.lyrics.LyricOrigin
import id.my.aurely.shared.domain.lyrics.LyricTiming
import id.my.aurely.shared.domain.lyrics.TimingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

const val LYRIC_FILL_MAX_S: Double = 7.0

const val LYRIC_CALIBRATE_LAG_S: Double = 0.75

enum class LyricRowState { Active, Past, Next }

fun lyricParentIndex(
    lines: List<LyricLine>,
    active: Int,
): Int {
    if (active < 0 || active >= lines.size || !lines[active].background) return -1
    for (i in active - 1 downTo 0) if (!lines[i].background) return i
    return -1
}

fun lyricAnchorIndex(
    lines: List<LyricLine>,
    active: Int,
): Int {
    val parent = lyricParentIndex(lines, active)
    return if (parent >= 0) parent else active
}

fun lyricRowState(
    index: Int,
    active: Int,
    parent: Int,
): LyricRowState =
    when {
        index == active || index == parent -> LyricRowState.Active
        index < active -> LyricRowState.Past
        else -> LyricRowState.Next
    }

enum class LyricSide { Center, Left, Right }

fun lyricSides(lines: List<LyricLine>): List<LyricSide> {
    val lead = lines.filter { !it.background }.map { it.agent ?: "v1" }
    if (lead.distinct().size < 2) return lines.map { LyricSide.Center }
    val main = lead.first()
    return lines.map { if ((it.agent ?: "v1") != main) LyricSide.Right else LyricSide.Left }
}

data class LyricFillSpan(
    val start: Double,
    val end: Double,
)

fun lyricFillSpan(
    lines: List<LyricLine>,
    index: Int,
): LyricFillSpan {
    val start = lines[index].time
    return LyricFillSpan(start, lines.getOrNull(index + 1)?.time ?: (start + LYRIC_FILL_MAX_S))
}

fun lyricSweepAllowed(
    line: LyricLine,
    timing: LyricTiming,
): Boolean = timing.mode == TimingMode.Exact && line.words.isNotEmpty() && line.text.isNotEmpty()

fun lyricRomanSweepAllowed(
    line: LyricLine,
    timing: LyricTiming,
): Boolean = timing.mode == TimingMode.Exact && line.transliterationWords.isNotEmpty() && !line.transliteration.isNullOrEmpty()

data class OffsetLabel(
    val zero: Boolean,
    val positive: Boolean,
    val tenths: Int,
)

fun offsetLabel(offset: Double): OffsetLabel {
    val tenths = floor(abs(offset) * 10 + 0.5).toInt()
    return OffsetLabel(zero = tenths == 0, positive = offset > 0, tenths = tenths)
}

fun tenthsText(tenths: Int): String = "${tenths / 10},${tenths % 10}"

fun nudgeOffset(
    offset: Double,
    deltaSteps: Int,
): Double = LyricOffset.clamp(offset + deltaSteps * LyricOffset.STEP_S)

fun calibratedOffset(
    timing: LyricTiming,
    lineTime: Double?,
    currentLyricTime: Double,
): Double? {
    if (timing.mode == TimingMode.Estimated || lineTime == null) return null
    return LyricOffset.clamp(lineTime + LYRIC_CALIBRATE_LAG_S - currentLyricTime)
}

fun lyricSeekSeconds(
    lineTime: Double,
    offset: Double,
    timing: LyricTiming,
    seekable: Boolean,
): Double? {
    if (!seekable || timing.mode == TimingMode.Estimated) return null
    return max(0.0, (lineTime - offset) * (if (timing.mode == TimingMode.Scaled) timing.ratio else 1.0))
}

sealed interface LyricHeader {
    data class Estimated(
        val audioSeconds: Int,
        val lyricSeconds: Int,
    ) : LyricHeader

    data class Scaled(
        val showControls: Boolean = true,
    ) : LyricHeader

    data object Hint : LyricHeader

    data object PlainEstimate : LyricHeader
}

private fun Double?.roundedSeconds(): Int = if (this == null || !isFinite()) 0 else floor(this + 0.5).toInt()

fun lyricHeader(
    timing: LyricTiming,
    audioDuration: Double?,
    lyricsDuration: Double?,
): LyricHeader =
    when (timing.mode) {
        TimingMode.Estimated -> LyricHeader.Estimated(audioDuration.roundedSeconds(), lyricsDuration.roundedSeconds())
        TimingMode.Scaled -> LyricHeader.Scaled()
        TimingMode.Exact -> LyricHeader.Hint
    }

fun showOffsetControls(timing: LyricTiming): Boolean = timing.mode != TimingMode.Estimated

data class LyricCredit(
    val origin: LyricOrigin,
    val perWord: Boolean,
    val attribution: LyricAttribution? = null,
)

fun lyricCredit(
    origin: LyricOrigin?,
    wordSynced: Boolean,
    attribution: LyricAttribution? = null,
): LyricCredit? = origin?.let { LyricCredit(it, wordSynced, attribution) }

fun lyricDisplayText(text: String): String = text.ifEmpty { "♪" }

fun sourceChipHighlighted(pinned: Boolean): Boolean = pinned
