package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.text.isJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

const val LEAD_S: Double = 0.45

const val TIMING_EXACT_S: Double = 2.0
const val SCALE_MIN_DIFF_S: Double = 8.0
const val SCALE_MIN: Double = 0.8
const val SCALE_MAX: Double = 1.25

enum class TimingMode { Exact, Scaled, Estimated }

data class LyricVersion(
    val lines: List<LyricLine>,
    val duration: Double?,
)

data class LyricTiming(
    val mode: TimingMode,
    val ratio: Double,
)

private fun Double?.usableDuration(): Boolean = this != null && isFinite() && this > 0.0

fun timingFor(
    audioDuration: Double?,
    lyricsDuration: Double?,
): LyricTiming {
    val known = audioDuration.usableDuration() && lyricsDuration != null
    if (!known) return LyricTiming(TimingMode.Exact, 1.0)
    val diff = abs(lyricsDuration!! - audioDuration!!)
    val ratio = audioDuration / lyricsDuration
    val mode =
        when {
            diff <= SCALE_MIN_DIFF_S -> TimingMode.Exact
            ratio in SCALE_MIN..SCALE_MAX -> TimingMode.Scaled
            else -> TimingMode.Estimated
        }
    return LyricTiming(mode, ratio)
}

fun lyricTime(
    position: Double,
    timing: LyricTiming,
): Double = if (timing.mode == TimingMode.Scaled) position / timing.ratio else position

fun pickVersion(
    primary: LyricVersion,
    alternatives: List<LyricVersion>,
    audioDuration: Double?,
): LyricVersion? {
    if (alternatives.isEmpty() || !audioDuration.usableDuration()) return null
    val audio = audioDuration!!

    fun gap(v: LyricVersion): Double = if (v.duration == null) Double.POSITIVE_INFINITY else abs(v.duration - audio)
    val best = alternatives.reduce { a, b -> if (gap(b) < gap(a)) b else a }
    return if (gap(best) <= gap(primary) - TIMING_EXACT_S) best else primary
}

private const val DURATION_STALE_SLACK_S = 2.0

private const val LYRIC_SPAN_MIN_FRACTION = 0.25

private const val LYRIC_SPAN_CHECK_MIN_AUDIO_S = 60.0

private const val LYRIC_SPAN_MAX_OVERRUN_S = 30.0

fun sanitizeAudioDuration(
    duration: Double?,
    position: Double,
): Double? {
    if (!duration.usableDuration()) return null
    if (position.isFinite() && position > duration!! + DURATION_STALE_SLACK_S) return null
    return duration
}

fun lyricSpanFitsAudio(
    lines: List<LyricLine>,
    audioDuration: Double?,
    ratio: Double = 1.0,
): Boolean {
    if (!audioDuration.usableDuration() || audioDuration!! < LYRIC_SPAN_CHECK_MIN_AUDIO_S) return true
    val filled = lines.filter { it.text.trimJs().isNotEmpty() }
    if (filled.size < 3) return true
    val scale = if (ratio.isFinite() && ratio > 0.0) ratio else 1.0
    val first = filled.first().time * scale
    val last = filled.last().time * scale
    if (first > audioDuration) return false
    if (last < audioDuration * LYRIC_SPAN_MIN_FRACTION) return false
    return last <= audioDuration + LYRIC_SPAN_MAX_OVERRUN_S
}

internal fun lineWeight(text: String): Double {
    var w = 0.0
    val s = text.trimJs()
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        val pair = ch.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()
        val script = !pair && (ch in '\u3040'..'\u30ff' || ch in '\u3400'..'\u9fff' || ch in '\uac00'..'\ud7af')
        w +=
            when {
                script -> 1.8
                !pair && ch.isJsWhitespace() -> 0.3
                else -> 1.0
            }
        i += if (pair) 2 else 1
    }
    return max(6.0, w)
}

fun estimateActive(
    texts: List<String>,
    position: Double,
    duration: Double?,
): Int {
    val total = sanitizeAudioDuration(duration, position) ?: return -1
    val filled = texts.indices.filter { texts[it].trimJs().isNotEmpty() }
    if (filled.isEmpty()) return -1
    val progress = min(1.0, max(0.0, (position / total - 0.06) / 0.86))
    val weights = filled.map { lineWeight(texts[it]) }
    val target = progress * weights.sum()
    var acc = 0.0
    for (k in filled.indices) {
        acc += weights[k]
        if (target < acc) return filled[k]
    }
    return filled.last()
}

fun activeLineIndex(
    lines: List<LyricLine>,
    timing: LyricTiming,
    position: Double,
    offset: Double,
    audioDuration: Double?,
): Int =
    if (timing.mode == TimingMode.Estimated) {
        estimateActive(lines.map { it.text }, position, audioDuration)
    } else {
        findActiveLine(lines, lyricTime(position, timing) + offset + LEAD_S)
    }

object LyricOffset {
    const val STEP_S: Double = 0.2
    const val MAX_S: Double = 30.0

    fun storageKey(trackKey: String?): String? = if (trackKey.isNullOrEmpty()) null else "aurely:lyricsOffset:${trackKey.lowercase()}"

    fun clamp(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = floor(value * 10 + 0.5) / 10
        return max(-MAX_S, min(MAX_S, rounded))
    }
}
