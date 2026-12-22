package id.my.aurely.shared.domain.lyrics

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

data class LyricFrame(
    val version: LyricVersion,
    val timing: LyricTiming,
    val activeLine: Int,
)

fun lyricSyncFlow(
    result: LyricsResult.Synced,
    position: Flow<Double>,
    audioDuration: Flow<Double?>,
    offset: Flow<Double>,
): Flow<LyricFrame> {
    val primary = LyricVersion(result.lines, result.duration)
    return flow {
        var picked: LyricVersion? = null
        var last: LyricFrame? = null
        combine(position, audioDuration, offset) { p, d, o -> Triple(p, d, o) }.collect { (p, rawDuration, o) ->
            val d = sanitizeAudioDuration(rawDuration, p)
            if (picked == null) picked = pickVersion(primary, result.alternatives, d)
            val chosen = picked ?: primary
            val version = chosen.takeIf { hasUsableTimes(it.lines) } ?: result.alternatives.firstOrNull { hasUsableTimes(it.lines) } ?: chosen
            var timing = if (hasUsableTimes(version.lines)) timingFor(d, version.duration) else LyricTiming(TimingMode.Estimated, 1.0)
            if (timing.mode != TimingMode.Estimated && !lyricSpanFitsAudio(version.lines, d, if (timing.mode == TimingMode.Scaled) timing.ratio else 1.0)) {
                timing = LyricTiming(TimingMode.Estimated, 1.0)
            }
            val frame = LyricFrame(version, timing, activeLineIndex(version.lines, timing, p, o, d))
            val before = last
            val changed =
                before == null || before.version !== frame.version || before.timing != frame.timing ||
                    before.activeLine != frame.activeLine
            if (changed) {
                last = frame
                emit(frame)
            }
        }
    }
}

internal fun hasUsableTimes(lines: List<LyricLine>): Boolean {
    if (lines.size < 5) return true
    if (lines.last().time - lines.first().time < lines.size * 0.5) return false
    return lines.groupingBy { it.time }.eachCount().values.max() <= lines.size / 2
}
