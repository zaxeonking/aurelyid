package com.musicverse.shared.playerui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/*
 * Gestur mini player (PAR-MINI-01..04). Port logika keputusan `MiniPlayer.tsx` (`onPointerDown/Move/endDrag`,
 * `shouldClose`, `rollDistance`) dan `services/playerSheet.ts` (`projectSheet`, `fingerToProgressVelocity`).
 * Murni: tanpa waktu sistem, tanpa Compose. Waktu masuk sebagai `timeMs` dari event sentuh (padanan
 * `event.timeStamp`). Compose hanya menerjemahkan [MiniFrame] ke transform dan [MiniRelease] ke aksi; animasi
 * tidak boleh memicu logika audio.
 */

/** Seret ke bawah (px) yang cukup untuk MENUTUP musik (PAR-MINI-01). */
const val MINI_CLOSE_DISTANCE: Float = 96f

/** Lemparan ke bawah (px/ms) yang cukup untuk menutup asal gerak >= [MINI_CLOSE_MIN_FLICK]. */
const val MINI_CLOSE_VELOCITY: Float = 0.7f
const val MINI_CLOSE_MIN_FLICK: Float = 40f

/** Lama kartu tenggelam saat ditutup (ms). */
const val MINI_CLOSE_MS: Long = 300L

/** Jarak gulungan jadi disc (px): dijepit 130..240, 40% lebar dock (PAR-MINI-02). */
const val MINI_ROLL_MIN: Float = 130f
const val MINI_ROLL_MAX: Float = 240f
const val MINI_ROLL_COMMIT: Float = 0.42f
const val MINI_ROLL_FLICK_VELOCITY: Float = 0.5f
const val MINI_ROLL_FLICK_MIN: Float = 28f

/** Lama kartu menyelesaikan gulungan penuh kartu -> disc (ms). Sebelumnya 380 (kecepatan legacy) terasa tersendat. */
const val MINI_ROLL_SETTLE_MS: Long = 560L

/**
 * Lama sisa gulungan dari progres [from] (0..1) sampai 1: sebanding dengan sisa jarak tetapi tidak kurang dari 55%
 * lama penuh, supaya gulungan yang sudah separuh jalan tidak terasa menyentak.
 */
fun miniRollRemainingMs(from: Float): Long {
    val left = 1f - from.coerceIn(0f, 1f)
    return (MINI_ROLL_SETTLE_MS * (0.55f + 0.45f * left)).toLong()
}

/**
 * Papan ketik membuka saat kartu mini tampil: kartu menggulung jadi disc DI BAWAH (tertutup papan ketik) selama
 * gulungan + serah-terima ke disc asli ([MINI_ROLL_SETTLE_MS] + 2 bingkai), baru disc naik ke atas papan ketik.
 */
const val KEYBOARD_MORPH_WAIT_MS: Long = MINI_ROLL_SETTLE_MS + 100L

/** Lama disc naik dari belakang papan ketik ke atasnya setelah gulungan selesai. */
const val DOCK_LIFT_MS: Int = 320

/** Proyeksi progres pemutar penuh saat dilepas di atas ini = buka (PAR-MINI-03). */
const val MINI_OPEN_PROJECTION: Float = 0.2f

/** Titik getar kecil "lepas sekarang = terbuka". */
const val MINI_OPEN_HAPTIC_AT: Float = 0.2f

/** Gerak minimal sebelum seretan dihitung (px). */
const val MINI_DRAG_START_PX: Float = 8f

/** Kecepatan yang lebih tua dari ini (ms sejak gerakan terakhir) dianggap berhenti: tanpa momentum. */
const val MINI_FRESH_MS: Long = 90L

/** Getar (ms) saat melewati titik keputusan, dan saat ditutup. */
const val MINI_HAPTIC_MS: Long = 10L
const val MINI_HAPTIC_CLOSE_MS: Long = 12L

/** Jarak tempuh bawaan bila mini player berupa gelembung / belum diukur: 88% tinggi layar. */
const val MINI_SHEET_FALLBACK_TRAVEL: Float = 0.88f

/** Pegas penyambung pemutar penuh (`OMEGA` legacy), dipakai Compose untuk animasi lepas. */
const val SHEET_SPRING_OMEGA: Float = 16f

enum class MiniDragMode { Horizontal, Vertical }

/** Arah dominan dikunci sejak seretan dimulai; di bawah ambang = belum mulai (null). */
fun lockMiniDragMode(
    dx: Float,
    dy: Float,
): MiniDragMode? {
    if (abs(dx) < MINI_DRAG_START_PX && abs(dy) < MINI_DRAG_START_PX) return null
    return if (abs(dx) > abs(dy)) MiniDragMode.Horizontal else MiniDragMode.Vertical
}

/** Rata-rata bergerak kecepatan (px/ms), seperti `d.velocity * 0.5 + (delta / dt) * 0.5`. `dt <= 0` = tak berubah. */
fun smoothVelocity(
    previous: Float,
    delta: Float,
    dtMs: Long,
): Float = if (dtMs > 0) previous * 0.5f + (delta / dtMs) * 0.5f else previous

/** Padanan `shouldClose`. */
fun shouldCloseMini(
    dy: Float,
    velocityPxPerMs: Float,
): Boolean = dy > MINI_CLOSE_DISTANCE || (velocityPxPerMs > MINI_CLOSE_VELOCITY && dy > MINI_CLOSE_MIN_FLICK)

/** Jarak gulungan: 40% lebar dock dijepit 130..240 (`rollDistance`). */
fun miniRollDistance(dockWidth: Float): Float = max(MINI_ROLL_MIN, min(MINI_ROLL_MAX, dockWidth * 0.4f))

/** Progres gulungan 0..1 dari geser samping [dx]. */
fun miniRollProgress(
    dx: Float,
    dockWidth: Float,
): Float = min(1f, abs(dx) / miniRollDistance(dockWidth))

/** Gulungan jadi disc bila cukup jauh, atau dilempar searah arah geser. */
fun shouldCommitRoll(
    roll: Float,
    dx: Float,
    vx: Float,
    dir: Int,
): Boolean {
    val flick =
        abs(vx) > MINI_ROLL_FLICK_VELOCITY && abs(dx) > MINI_ROLL_FLICK_MIN && (if (vx > 0f) 1 else -1) == dir
    return roll >= MINI_ROLL_COMMIT || flick
}

/**
 * Tampilan kartu saat diseret ke BAWAH (`applyDrag`): melewati titik tutup terasa makin berat (karet 0,35), kartu
 * mengecil sampai 10% dan memudar sampai 55%.
 */
data class MiniCloseDrag(
    val translateY: Float,
    val scale: Float,
    val alpha: Float,
)

fun miniCloseDrag(dy: Float): MiniCloseDrag {
    if (dy <= 0f) return MiniCloseDrag(0f, 1f, 1f)
    val shown = if (dy <= MINI_CLOSE_DISTANCE) dy else MINI_CLOSE_DISTANCE + (dy - MINI_CLOSE_DISTANCE) * 0.35f
    val p = min(shown / (MINI_CLOSE_DISTANCE * 1.15f), 1f)
    return MiniCloseDrag(shown, 1f - p * 0.1f, 1f - p * 0.55f)
}

// ---- Lapisan pemutar penuh (playerSheet.ts) ----

/** Progres 0 = mini, 1 = penuh. Dijepit. */
fun clamp01(value: Float): Float = if (value < 0f) 0f else if (value > 1f) 1f else value

/** Kecepatan jari (px/ms, + = ke bawah) -> kecepatan progres (per detik, + = menuju terbuka). */
fun fingerToProgressVelocity(
    pxPerMs: Float,
    travel: Float,
): Float = if (pxPerMs == 0f) 0f else (-pxPerMs * 1000f) / travel

/** Posisi akhir yang diperkirakan bila dilepas: progres + momentum 0,18 dtk. */
fun projectSheet(
    progress: Float,
    velocityPerSec: Float,
): Float = progress + velocityPerSec * 0.18f

/** Jarak tempuh (px): tinggi layar bila gelembung/belum diukur; selain itu dijepit 35%..100% tinggi. */
fun sheetTravel(
    screenHeight: Float,
    dockBottom: Float?,
    cardHeight: Float?,
): Float {
    if (dockBottom != null && cardHeight != null && cardHeight > 0f && dockBottom > 0f) {
        return min(screenHeight, max(screenHeight * 0.35f, dockBottom - cardHeight))
    }
    return screenHeight * MINI_SHEET_FALLBACK_TRAVEL
}

/**
 * Pegas teredam kritis bentuk tertutup (`tick` legacy): stabil di frame rate berapa pun. Mengembalikan posisi dan
 * kecepatan pada detik [t] untuk gerak dari [from] ke [target] dengan kecepatan awal [velocity] (progres/dtk).
 */
data class SpringSample(
    val position: Float,
    val velocity: Float,
)

fun sheetSpring(
    from: Float,
    target: Float,
    velocity: Float,
    t: Float,
): SpringSample {
    val a = from - target
    val b = velocity + SHEET_SPRING_OMEGA * a
    val decay = exp(-SHEET_SPRING_OMEGA * t)
    val x = target + (a + b * t) * decay
    val v = (b - SHEET_SPRING_OMEGA * (a + b * t)) * decay
    return SpringSample(x, v)
}

/** Pegas dianggap selesai: dekat target dan hampir diam, atau melewati batas aman 1,6 dtk. */
fun sheetSpringSettled(
    sample: SpringSample,
    target: Float,
    t: Float,
): Boolean = (abs(sample.position - target) < 0.0015f && abs(sample.velocity) < 0.03f) || t >= 1.6f

// ---- Mesin gestur kartu ----

/** Keadaan visual yang harus ditampilkan setelah satu event gerak. */
sealed interface MiniFrame {
    /** Belum melewati ambang seret. */
    data object Idle : MiniFrame

    /** Geser samping: kartu menggulir jadi disc. [dir] -1 kiri, 1 kanan. */
    data class Roll(
        val dir: Int,
        val progress: Float,
        val haptic: Boolean,
    ) : MiniFrame

    /** Seret ke atas: pemutar penuh ikut naik 1:1. */
    data class Sheet(
        val progress: Float,
        val haptic: Boolean,
        val first: Boolean,
    ) : MiniFrame

    /** Seret ke bawah: kartu turun/mengecil/memudar. [sheetReset] = lapisan penuh baru dikembalikan ke [base]. */
    data class Close(
        val drag: MiniCloseDrag,
        val haptic: Boolean,
        val sheetReset: Boolean,
        /** Progres lapisan penuh yang harus dipulihkan bila [sheetReset] (progres awal seretan). */
        val sheetProgress: Float = 0f,
    ) : MiniFrame
}

/** Keputusan saat jari dilepas / dibatalkan. */
sealed interface MiniRelease {
    /** Bukan seretan (ketuk): biarkan klik biasa lewat. */
    data object Tap : MiniRelease

    data class CommitRoll(val dir: Int) : MiniRelease

    data object CancelRoll : MiniRelease

    /** Buka pemutar penuh; [velocity] dalam progres/dtk untuk pegas. */
    data class OpenSheet(val velocity: Float) : MiniRelease

    /** Lapisan penuh kembali menutup. [then] = tindak lanjut seretan ke bawah (tutup musik atau pegas kembali). */
    data class CancelSheet(val velocity: Float, val then: MiniRelease?) : MiniRelease

    data object CloseMusic : MiniRelease

    data object SpringBack : MiniRelease
}

/**
 * Mesin gestur kartu mini. Satu instance per sentuhan beruntun; [down] mereset. Padanan `drag.current` legacy.
 * [dockWidth] dan [travel] diberikan pemanggil (diukur saat gestur mulai); [sheetHeld]/[sheetBase] mewakili
 * lapisan yang "ditangkap" di tengah gerak (`getSheetHold`/`getSheetProgress`).
 */
class MiniCardGesture(
    private val dockWidth: Float,
    private val travel: Float,
    private val sheetBase: Float = 0f,
) {
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var velocity = 0f
    private var vx = 0f
    private var active = false
    private var crossed = false
    private var sheet = false
    private var mode: MiniDragMode? = null
    private var dir = 1
    private var roll = 0f
    private var sheetProgressNow = 0f

    val isActive: Boolean get() = active
    val dragMode: MiniDragMode? get() = mode
    val sheetProgress: Float get() = sheetProgressNow

    fun down(
        x: Float,
        y: Float,
        timeMs: Long,
    ) {
        startX = x
        startY = y
        lastX = x
        lastY = y
        lastT = timeMs
        velocity = 0f
        vx = 0f
        active = false
        crossed = false
        sheet = false
        mode = null
        roll = 0f
        sheetProgressNow = 0f
    }

    fun move(
        x: Float,
        y: Float,
        timeMs: Long,
    ): MiniFrame {
        val dx = x - startX
        val dy = y - startY
        if (!active) {
            val locked = lockMiniDragMode(dx, dy) ?: return MiniFrame.Idle
            mode = locked
            active = true
            if (locked == MiniDragMode.Horizontal) {
                dir = if (dx > 0f) 1 else -1
                roll = 0f
                crossed = false
            }
        }
        if (mode == MiniDragMode.Horizontal) {
            val dtx = timeMs - lastT
            if (dtx > 0) vx = vx * 0.5f + ((x - lastX) / dtx) * 0.5f
            lastX = x
            lastT = timeMs
            // Jari berbalik melewati titik awal: disc pindah ke sisi seberang.
            if (dx != 0f && (if (dx > 0f) 1 else -1) != dir) dir = if (dx > 0f) 1 else -1
            roll = miniRollProgress(dx, dockWidth)
            val nowCrossed = roll >= MINI_ROLL_COMMIT
            val haptic = nowCrossed != crossed && nowCrossed
            crossed = nowCrossed
            return MiniFrame.Roll(dir, roll, haptic)
        }
        val dt = timeMs - lastT
        velocity = smoothVelocity(velocity, y - lastY, dt)
        lastY = y
        lastT = timeMs

        if (dy < -MINI_DRAG_START_PX) {
            val first = !sheet
            if (first) {
                sheet = true
                sheetProgressNow = sheetBase
            }
            val progress = clamp01(sheetBase + (-dy - MINI_DRAG_START_PX) / travel)
            sheetProgressNow = progress
            val projected = projectSheet(progress, fingerToProgressVelocity(velocity, travel)) > MINI_OPEN_HAPTIC_AT
            val haptic = projected != crossed && projected
            crossed = projected
            return MiniFrame.Sheet(progress, haptic, first)
        }
        var reset = false
        if (sheet) {
            // Jari kembali melewati titik awal: lapisan menutup lagi, seretan berlanjut sebagai seretan ke bawah.
            sheetProgressNow = sheetBase
            reset = true
        }
        val nowCrossed = dy > MINI_CLOSE_DISTANCE
        val haptic = nowCrossed != crossed && nowCrossed
        crossed = nowCrossed
        return MiniFrame.Close(miniCloseDrag(dy), haptic, reset, sheetProgressNow)
    }

    /** [cancelled] = ACTION_CANCEL. Mengembalikan null bila tak ada seretan aktif (ketuk / sentuhan lain). */
    fun up(
        x: Float,
        y: Float,
        timeMs: Long,
        cancelled: Boolean,
    ): MiniRelease {
        if (!active) return MiniRelease.Tap
        active = false
        val dy = y - startY
        val fresh = timeMs - lastT < MINI_FRESH_MS
        val v = if (fresh) velocity else 0f
        if (mode == MiniDragMode.Horizontal) {
            val dx = x - startX
            val vxNow = if (fresh) vx else 0f
            return if (!cancelled && shouldCommitRoll(roll, dx, vxNow, dir)) MiniRelease.CommitRoll(dir) else MiniRelease.CancelRoll
        }
        if (sheet) {
            sheet = false
            if (dy >= -MINI_DRAG_START_PX) {
                val then = if (!cancelled && shouldCloseMini(dy, v)) MiniRelease.CloseMusic else MiniRelease.SpringBack
                return MiniRelease.CancelSheet(0f, then)
            }
            val pv = if (cancelled) 0f else fingerToProgressVelocity(v, travel)
            val open = !cancelled && projectSheet(sheetProgressNow, pv) > MINI_OPEN_PROJECTION
            return if (open) MiniRelease.OpenSheet(pv) else MiniRelease.CancelSheet(pv, null)
        }
        return if (!cancelled && shouldCloseMini(dy, v)) MiniRelease.CloseMusic else MiniRelease.SpringBack
    }
}

// ---- Gelembung (MiniBubble.tsx) ----

/** Diameter disc (dp). Sama dengan legacy (`h-[72px] w-[72px]` di MiniBubble.tsx). */
const val BUBBLE_SIZE: Float = 72f
const val BUBBLE_TAP_SLOP: Float = 8f
const val BUBBLE_HOLD_MS: Long = 450L
const val BUBBLE_FLICK_UP_PX: Float = 48f
const val BUBBLE_HOLD_HAPTIC_MS: Long = 20L
const val BUBBLE_MAX_DRAG_DOWN: Float = 12f
const val BUBBLE_DRAG_SCALE: Float = 1.08f

enum class MiniSide { Left, Right }

/** Posisi x gelembung saat diam: kanan = lebar dock - [BUBBLE_SIZE], kiri = 0. */
fun bubbleBaseX(
    side: MiniSide,
    dockWidth: Float,
): Float = if (side == MiniSide.Right) max(0f, dockWidth - BUBBLE_SIZE) else 0f

/** Sisi tujuan setelah seret: pusat gelembung < setengah lebar = kiri. */
fun bubbleTargetSide(
    side: MiniSide,
    dx: Float,
    dockWidth: Float,
): MiniSide {
    val center = bubbleBaseX(side, dockWidth) + dx + BUBBLE_SIZE / 2f
    return if (center < dockWidth / 2f) MiniSide.Left else MiniSide.Right
}

/** Offset gelembung selama diseret: bebas ke samping, ke bawah paling 12 px. */
fun bubbleDragOffsetY(dy: Float): Float = min(BUBBLE_MAX_DRAG_DOWN, dy)

sealed interface BubbleOutcome {
    /** Tahan >= 450 ms: putar/jeda (BUKAN membuka). */
    data object HoldToggle : BubbleOutcome

    data object Expand : BubbleOutcome

    data class ChangeSide(val side: MiniSide) : BubbleOutcome

    /** Dilepas tanpa perubahan (kembali ke sisi semula) atau dibatalkan. */
    data object Settle : BubbleOutcome
}

/**
 * Mesin gestur gelembung. Penahan ([BUBBLE_HOLD_MS]) dijalankan pemanggil dengan timer; saat timer habis ia
 * memanggil [holdElapsed]. Klik susulan setelah lepas harus ditelan pemanggil bila [up] mengembalikan non-null.
 */
class BubbleGesture(
    private val side: MiniSide,
    private val dockWidth: Float,
) {
    private var startX = 0f
    private var startY = 0f
    private var moved = false
    private var held = false
    private var down = false

    val isMoved: Boolean get() = moved

    fun down(
        x: Float,
        y: Float,
    ) {
        startX = x
        startY = y
        moved = false
        held = false
        down = true
    }

    /** True = ini saat pertama melewati ambang gerak (batalkan timer tahan, tangkap pointer). */
    fun move(
        x: Float,
        y: Float,
    ): Boolean {
        if (!down || moved) return false
        if (hypot(x - startX, y - startY) < BUBBLE_TAP_SLOP) return false
        moved = true
        return true
    }

    /** Timer tahan habis. False = diabaikan (sudah bergeser / sudah lepas). */
    fun holdElapsed(): Boolean {
        if (!down || moved) return false
        held = true
        return true
    }

    fun dragOffset(
        x: Float,
        y: Float,
    ): Pair<Float, Float>? = if (moved) (x - startX) to bubbleDragOffsetY(y - startY) else null

    fun up(
        x: Float,
        y: Float,
        cancelled: Boolean,
    ): BubbleOutcome? {
        if (!down) return null
        down = false
        if (cancelled) return BubbleOutcome.Settle
        if (held) return BubbleOutcome.HoldToggle
        if (!moved) return BubbleOutcome.Expand
        val dx = x - startX
        val dy = y - startY
        if (dy < -BUBBLE_FLICK_UP_PX && abs(dy) > abs(dx)) return BubbleOutcome.Expand
        val target = bubbleTargetSide(side, dx, dockWidth)
        return if (target != side) BubbleOutcome.ChangeSide(target) else BubbleOutcome.Settle
    }
}

/** Keyboard pada gelembung: ← kiri, → kanan, ↑ membuka. */
sealed interface BubbleKey {
    data object Left : BubbleKey

    data object Right : BubbleKey

    data object Up : BubbleKey
}

fun bubbleKeyOutcome(key: BubbleKey): BubbleOutcome =
    when (key) {
        BubbleKey.Left -> BubbleOutcome.ChangeSide(MiniSide.Left)
        BubbleKey.Right -> BubbleOutcome.ChangeSide(MiniSide.Right)
        BubbleKey.Up -> BubbleOutcome.Expand
    }
