package id.my.aurely.shared.playerui

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round

const val MINI_FLY_MS: Float = 600f
const val MINI_FLY_TAIL_MS: Float = 140f
const val MINI_FLY_SLOT_OUT_MS: Float = 200f
const val MINI_FLY_TOTAL_MS: Float = MINI_FLY_MS + MINI_FLY_SLOT_OUT_MS
const val MINI_CARD_GROW_MS: Float = 460f

fun cubicBezier(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    t: Float,
): Float {
    val x = clamp01(t)
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    fun bx(s: Float): Float {
        val m = 1f - s
        return 3f * m * m * s * x1 + 3f * m * s * s * x2 + s * s * s
    }

    fun by(s: Float): Float {
        val m = 1f - s
        return 3f * m * m * s * y1 + 3f * m * s * s * y2 + s * s * s
    }
    var lo = 0f
    var hi = 1f
    var s = x
    repeat(24) {
        s = (lo + hi) / 2f
        if (bx(s) < x) lo = s else hi = s
    }
    return by(s)
}

fun miniSettle(t: Float): Float = cubicBezier(0.32f, 0.72f, 0f, 1f, t)

data class MiniCardGrow(
    val clip: MiniRollClip,
    val alpha: Float,
)

fun miniCardGrow(
    ms: Float,
    dir: Int,
    w: Float,
    h: Float,
    offX: Float = 0f,
    offY: Float = 0f,
): MiniCardGrow {
    val t = clamp01(ms / MINI_CARD_GROW_MS)
    val p = miniSettle(t)
    val fromTop = max(0f, h - BUBBLE_SIZE)
    val fromLeft = if (dir > 0) max(0f, w - BUBBLE_SIZE) else 0f
    val fromRight = if (dir > 0) 0f else max(0f, w - BUBBLE_SIZE)
    val end = -MINI_ROLL_SHADOW_PAD
    fun mix(
        a: Float,
        b: Float,
    ) = a + (b - a) * p
    val clip =
        MiniRollClip(
            top = mix(fromTop + offY, end),
            right = mix(fromRight - offX, end),
            bottom = mix(-offY, end),
            left = mix(fromLeft + offX, end),
            radius = mix(BUBBLE_SIZE / 2f, MINI_ROLL_START_RADIUS),
        )
    val alpha = 0.4f + 0.6f * miniSettle(t / 0.35f)
    return MiniCardGrow(clip, alpha)
}

fun miniFlyCoverAlpha(ms: Float): Float = clamp01((ms - MINI_FLY_MS) / MINI_FLY_TAIL_MS)

fun miniFlyDisc(
    ms: Float,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    startAngle: Float,
    cw: Float,
): MiniRollDisc {
    val t = clamp01(ms / MINI_FLY_MS)
    val glide = cubicBezier(0.3f, 0.1f, 0.2f, 1f, t)
    val dx = x1 - x0
    val dy = y1 - y0
    val turns = max(1, round(hypot(dx, dy) / (PI.toFloat() * BUBBLE_SIZE)).toInt())
    val rot = (if (dx < 0f) -1f else 1f) * 360f * turns
    val shape = cubicBezier(0.4f, 0f, 0.2f, 1f, (ms - 0.2f * MINI_FLY_MS) / (0.8f * MINI_FLY_MS))
    val spinT = cubicBezier(0.4f, 0f, 0.2f, 1f, ms / (0.8f * MINI_FLY_MS))
    val back = if (startAngle > 180f) 360f else 0f
    val s0 = if (cw > 0f) cw / BUBBLE_SIZE else 1f
    val chrome = 1f - cubicBezier(0f, 0f, 0.58f, 1f, ms / (0.35f * MINI_FLY_MS))
    return MiniRollDisc(
        x = x0 + dx * glide,
        y = y0 + dy * glide,
        scale = 1f + (s0 - 1f) * shape,
        alpha = 1f - clamp01((ms - MINI_FLY_MS) / MINI_FLY_TAIL_MS),
        rotationDeg = rot * glide + startAngle + (back - startAngle) * spinT,
        grow = 1f - shape,
        chromeAlpha = 1f - shape,
        ringAlpha = chrome,
        holeAlpha = chrome,
        ringReveal = 1f,
    )
}

fun miniFlySlot(ms: Float): MiniSlot =
    if (ms < MINI_FLY_MS) {
        val p = miniSettle(ms / (MINI_FLY_MS * 0.55f))
        MiniSlot(p, 0.4f + 0.6f * p)
    } else {
        MiniSlot(1f - clamp01((ms - MINI_FLY_MS) / MINI_FLY_SLOT_OUT_MS), 1f)
    }
