package id.my.aurely.shared.playerui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

const val MINI_ROLL_SHADOW_PAD: Float = 48f

const val MINI_ROLL_START_RADIUS: Float = 24f

fun miniSmooth(t: Float): Float {
    val c = clamp01(t)
    return c * c * (3f - 2f * c)
}

data class MiniRollClip(
    val top: Float,
    val right: Float,
    val bottom: Float,
    val left: Float,
    val radius: Float,
)

fun miniRollClip(
    e: Float,
    dir: Int,
    w: Float,
    h: Float,
): MiniRollClip {
    val p = clamp01(e)
    val discTop = max(0f, h - BUBBLE_SIZE)
    val discLeft = if (dir > 0) max(0f, w - BUBBLE_SIZE) else 0f
    val discRight = if (dir > 0) 0f else max(0f, w - BUBBLE_SIZE)
    fun inset(target: Float): Float =
        if (p <= 0.1f) -MINI_ROLL_SHADOW_PAD * (1f - p / 0.1f) else target * miniSmooth((p - 0.1f) / 0.9f)
    val radius = MINI_ROLL_START_RADIUS + (BUBBLE_SIZE / 2f - MINI_ROLL_START_RADIUS) * miniSmooth(p)
    return MiniRollClip(inset(discTop), inset(discRight), inset(0f), inset(discLeft), radius)
}

fun miniRollCardAlpha(e: Float): Float = if (e <= 0.3f) 1f else 1f - miniSmooth((e - 0.3f) / 0.55f)

fun miniRollCoverAlpha(e: Float): Float = if (e <= 0f) 1f else max(0f, 1f - e / 0.05f)

data class MiniRollDisc(
    val x: Float,
    val y: Float,
    val scale: Float,
    val alpha: Float,
    val rotationDeg: Float,
    val grow: Float,
    val chromeAlpha: Float,
    val ringAlpha: Float,
    val holeAlpha: Float,
    val ringReveal: Float,
)

fun miniRollDisc(
    e: Float,
    dir: Int,
    w: Float,
    h: Float,
    cx: Float,
    cy: Float,
    cw: Float,
): MiniRollDisc {
    val p = clamp01(e)
    val grow = miniSmooth(p / 0.4f)
    val roll = miniSmooth((p - 0.25f) / 0.75f)
    val travel = 0.18f * grow + 0.82f * roll
    val startLeft = cx - BUBBLE_SIZE / 2f
    val endLeft = if (dir > 0) max(0f, w - BUBBLE_SIZE) else 0f
    val x = startLeft + (endLeft - startLeft) * travel
    val y = (cy + BUBBLE_SIZE / 2f - h) * (1f - travel)
    val s0 = if (cw > 0f) cw / BUBBLE_SIZE else 1f
    val turns = max(1, round(abs(endLeft - startLeft) / (PI.toFloat() * BUBBLE_SIZE)).toInt())
    return MiniRollDisc(
        x = x,
        y = y,
        scale = s0 + (1f - s0) * grow,
        alpha = min(1f, p / 0.05f),
        rotationDeg = dir * 360f * turns * travel,
        grow = grow,
        chromeAlpha = miniSmooth((p - 0.15f) / 0.3f),
        ringAlpha = miniSmooth((p - 0.5f) / 0.3f),
        holeAlpha = miniSmooth((p - 0.55f) / 0.35f),
        ringReveal = miniSmooth((p - 0.5f) / 0.5f),
    )
}

data class MiniSlot(
    val alpha: Float,
    val scale: Float,
)

fun miniRollSlot(e: Float): MiniSlot =
    if (e <= 0f) {
        MiniSlot(0f, 1f)
    } else {
        MiniSlot(min(1f, e / 0.05f) * (1f - miniSmooth((e - 0.3f) / 0.5f)), 1f - 0.4f * miniSmooth(e / 0.7f))
    }
