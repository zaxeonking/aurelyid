package id.my.aurely.shared.domain.lyrics

import kotlin.math.max

const val LYRIC_JUMP_LEAD_IN_S: Double = 2.0

fun lyricJumpSeconds(
    lineTimeSeconds: Double,
    offset: Double = 0.0,
    leadIn: Double = LYRIC_JUMP_LEAD_IN_S,
): Double {
    val safeOffset = if (offset.isFinite()) offset else 0.0
    val target = lineTimeSeconds - safeOffset - leadIn
    return if (target.isFinite()) max(0.0, target) else 0.0
}
