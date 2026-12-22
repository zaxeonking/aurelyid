package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.text.trimJs

const val PLAUSIBLE_MIN_LINES = 3

const val PLAUSIBLE_MAX_OVERRUN_S = 12.0

fun plausibleFor(
    lines: List<LyricLine>,
    durationSeconds: Double?,
): Boolean {
    if (lines.count { it.text.trimJs().isNotEmpty() } < PLAUSIBLE_MIN_LINES) return false
    if (durationSeconds == null) return true
    val last = lines.last()
    val lastTime = last.end ?: last.time
    return lastTime <= durationSeconds + PLAUSIBLE_MAX_OVERRUN_S && lines[0].time <= durationSeconds
}
