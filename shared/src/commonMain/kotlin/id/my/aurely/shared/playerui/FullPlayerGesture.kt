package id.my.aurely.shared.playerui

import kotlin.math.abs
import kotlin.math.pow

const val FULL_CLOSE_PROJECTION: Float = 0.8f

const val FULL_ITEM_START: Float = 0.3f
const val FULL_ITEM_STEP: Float = 0.05f
const val FULL_ITEM_SPAN: Float = 0.4f

const val FULL_BG_FADE: Float = 0.18f

const val FULL_SHEET_RADIUS: Float = 28f

const val FULL_ITEM_RISE: Float = 16f

const val FULL_FRESH_MS: Long = 90L

fun sheetOffsetY(
    p: Float,
    travel: Float,
): Float = (1f - clamp01(p)) * travel

const val FULL_BG_OPAQUE_AT: Float = 0.10f

fun fullBgAlpha(p: Float): Float {
    if (p >= FULL_BG_OPAQUE_AT) return 1f
    val inv = 1f - clamp01(p) / FULL_BG_OPAQUE_AT
    return 1f - inv * inv * inv
}

fun fullSheetRadius(p: Float): Float =
    when {
        p >= 1f -> 0f
        p >= 0.97f -> kotlin.math.round(FULL_SHEET_RADIUS * (1f - p) / 0.03f)
        else -> FULL_SHEET_RADIUS
    }

data class ItemReveal(
    val t: Float,
    val offsetY: Float,
)

fun fullItemReveal(
    p: Float,
    index: Int,
): ItemReveal {
    val t = clamp01((p - (FULL_ITEM_START + index * FULL_ITEM_STEP)) / FULL_ITEM_SPAN)
    return ItemReveal(t, if (t >= 1f) 0f else (1f - t) * FULL_ITEM_RISE)
}

data class CoverFlight(
    val scale: Float,
    val dx: Float,
    val dy: Float,
)

data class CoverBox(
    val left: Float,
    val top: Float,
    val width: Float,
)

fun coverFlight(
    p: Float,
    mini: CoverBox,
    full: CoverBox,
    sheetY: Float,
): CoverFlight {
    val s0 = if (full.width > 0f) mini.width / full.width else 1f
    val c = coverFlightProgress(p)
    val scale = s0 + (1f - s0) * c
    val left = mini.left + (full.left - mini.left) * c
    val top = mini.top + (full.top - mini.top) * c
    return CoverFlight(scale, left - full.left, top - (full.top + sheetY))
}

const val COVER_FLIGHT_POWER: Float = 1.5f

fun coverFlightProgress(p: Float): Float = clamp01(p).pow(COVER_FLIGHT_POWER)

fun fullBackdropAlpha(p: Float): Float {
    val t = clamp01((p - 0.55f) / 0.45f)
    return t * t * (3f - 2f * t)
}

fun coverFadeAlpha(
    p: Float,
    hasOrigin: Boolean,
): Float = if (!hasOrigin && p < FULL_BG_FADE) clamp01(p) / FULL_BG_FADE else 1f

sealed interface FullDragFrame {
    data object None : FullDragFrame

    data object Abandon : FullDragFrame

    data class Drag(
        val progress: Float,
        val haptic: Boolean,
    ) : FullDragFrame
}

sealed interface FullDragRelease {
    data object None : FullDragRelease

    data class Close(val velocity: Float) : FullDragRelease

    data class Stay(val velocity: Float) : FullDragRelease
}

class FullSheetDrag(
    private val travel: Float,
) {
    private var startX = 0f
    private var startY = 0f
    private var claimY = 0f
    private var base = 1f
    private var lastY = 0f
    private var lastT = 0L
    private var velocity = 0f
    private var tracking = false
    private var dragging = false
    private var crossed = false
    private var progress = 1f

    val isDragging: Boolean get() = dragging

    fun down(
        x: Float,
        y: Float,
        timeMs: Long,
        blocked: Boolean,
        closing: Boolean,
    ) {
        tracking = !blocked && !closing
        dragging = false
        crossed = false
        startX = x
        startY = y
        lastY = y
        lastT = timeMs
        velocity = 0f
    }

    fun move(
        x: Float,
        y: Float,
        timeMs: Long,
        currentProgress: Float,
        contentAtTop: Boolean,
    ): FullDragFrame {
        if (!tracking) return FullDragFrame.None
        val dx = x - startX
        val dy = y - startY
        if (!dragging) {
            if (abs(dx) < 8f && abs(dy) < 8f) return FullDragFrame.None
            if (dy < 0f || abs(dx) > abs(dy) || !contentAtTop) {
                tracking = false
                return FullDragFrame.Abandon
            }
            dragging = true
            base = currentProgress
            claimY = y
            lastY = y
            lastT = timeMs
            velocity = 0f
        }
        velocity = smoothVelocity(velocity, y - lastY, timeMs - lastT)
        lastY = y
        lastT = timeMs
        progress = clamp01(base - (y - claimY) / travel)
        val over = projectSheet(progress, fingerToProgressVelocity(velocity, travel)) < FULL_CLOSE_PROJECTION
        val haptic = over != crossed && over
        crossed = over
        return FullDragFrame.Drag(progress, haptic)
    }

    fun up(
        timeMs: Long,
        cancelled: Boolean,
    ): FullDragRelease {
        val was = tracking && dragging
        tracking = false
        dragging = false
        if (!was) return FullDragRelease.None
        val pv = if (cancelled || timeMs - lastT > FULL_FRESH_MS) 0f else fingerToProgressVelocity(velocity, travel)
        val close = !cancelled && projectSheet(progress, pv) < FULL_CLOSE_PROJECTION
        return if (close) FullDragRelease.Close(pv) else FullDragRelease.Stay(pv)
    }
}

enum class CoverTarget { Thumbnail, MiniCard, Disc, Fade }

fun coverCloseTarget(
    origin: CoverTarget,
    sameTrackAsOrigin: Boolean,
    miniCardShown: Boolean,
    discShown: Boolean,
): CoverTarget =
    when {
        origin == CoverTarget.Thumbnail && sameTrackAsOrigin -> CoverTarget.Thumbnail
        miniCardShown -> CoverTarget.MiniCard
        discShown -> CoverTarget.Disc
        else -> CoverTarget.Fade
    }
