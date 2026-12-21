package com.musicverse.shared.playerui

import kotlin.math.abs
import kotlin.math.pow

/*
 * Pemutar penuh (PAR-FULL-01..04): seret-tutup dan koreografi buka/tutup. Port `FullPlayer.tsx` (`renderSheet`,
 * efek seret sentuh) dan keputusan `CLOSE_PROJECTION`. Murni; Compose hanya membaca angkanya.
 */

/** Proyeksi progres (posisi + momentum) di bawah ini saat dilepas = tutup: cukup ~20% jarak atau lemparan ringan. */
const val FULL_CLOSE_PROJECTION: Float = 0.8f

/** Awal (progres) dan lebar tiap tahap kemunculan elemen: bergantian satu per satu seiring lapisan naik. */
const val FULL_ITEM_START: Float = 0.3f
const val FULL_ITEM_STEP: Float = 0.05f
const val FULL_ITEM_SPAN: Float = 0.4f

/** Jarak progres latar memudar penuh; sampul tanpa titik awal memudar dalam jarak yang sama. */
const val FULL_BG_FADE: Float = 0.18f

/** Sudut atas lapisan (dp); mengecil ke 0 hanya di 3% terakhir supaya mask tidak digambar ulang tiap frame. */
const val FULL_SHEET_RADIUS: Float = 28f

/** Tinggi geser elemen yang baru muncul (dp). */
const val FULL_ITEM_RISE: Float = 16f

/** Jari diam lebih lama dari ini sebelum dilepas = tanpa momentum. */
const val FULL_FRESH_MS: Long = 90L

/** Posisi lapisan (dp/px) untuk progres [p]: 0 = penuh, [travel] = di posisi mini. */
fun sheetOffsetY(
    p: Float,
    travel: Float,
): Float = (1f - clamp01(p)) * travel

/** Progres tempat latar lapisan sudah pekat penuh (isi halaman di belakang tidak boleh tembus lebih lama dari ini). */
const val FULL_BG_OPAQUE_AT: Float = 0.10f

/**
 * Kepekatan latar lapisan pemutar penuh. Naik cepat di awal (ease-out kubik) lalu pekat penuh di
 * [FULL_BG_OPAQUE_AT]: di progres kecil isi halaman (kartu, teks) tidak lagi tembus dan bertumpuk dengan
 * mini player; sebelumnya linear sampai [FULL_BG_FADE] sehingga setengah jalan latar baru ~50%.
 */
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

/** Kemunculan elemen ke-[index] (0 = sampul/judul, dst.): alfa/progres 0..1 dan jarak geser ke atas. */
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

/** Sampul terbang dari kotak mini ke kotak penuh: skala, dan geser lokal terhadap lapisan yang sendiri bergeser. */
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
    // Sampul memakai progres sendiri (p^2) yang tertinggal dari kotak morph (linear): saat menutup sampul mengecil
    // lebih dulu dan selalu muat di dalam garis tepi kotak; sebelumnya sampul (kotak selebar layar+) masih lebih
    // lebar dari kartu di tengah jalan sehingga menyembul keluar garis. Ujung 0 dan 1 tetap sama persis.
    val c = coverFlightProgress(p)
    val scale = s0 + (1f - s0) * c
    val left = mini.left + (full.left - mini.left) * c
    val top = mini.top + (full.top - mini.top) * c
    return CoverFlight(scale, left - full.left, top - (full.top + sheetY))
}

/**
 * Pangkat kurva terbang sampul. Dulu 2 (p^2): sampul tertahan kecil di pojok kartu hampir sepanjang buka dan baru melonjak di
 * ujung, terasa tidak halus. 1,5 tetap tertinggal dari kotak morph (p) sehingga sampul selalu muat di dalam garis tepi
 * (syarat: c <= p), tetapi mulai membesar jauh lebih awal.
 */
const val COVER_FLIGHT_POWER: Float = 1.5f

/** Progres terbang sampul untuk progres sheet [p]: 0 -> 0, 1 -> 1, tertinggal dari [p] di tengah jalan. */
fun coverFlightProgress(p: Float): Float = clamp01(p).pow(COVER_FLIGHT_POWER)

/** Kepekatan latar buram (salinan sampul) di pemutar penuh: baru muncul di akhir buka, hilang lebih dulu saat menutup. */
fun fullBackdropAlpha(p: Float): Float {
    val t = clamp01((p - 0.55f) / 0.45f)
    return t * t * (3f - 2f * t)
}

/** Sampul tanpa titik awal (gelembung/belum ada): memudar masuk di jarak [FULL_BG_FADE]. */
fun coverFadeAlpha(
    p: Float,
    hasOrigin: Boolean,
): Float = if (!hasOrigin && p < FULL_BG_FADE) clamp01(p) / FULL_BG_FADE else 1f

sealed interface FullDragFrame {
    /** Belum jadi seretan (di bawah ambang) atau bukan milik kita. */
    data object None : FullDragFrame

    /** Gestur dilepas ke penggulir/lainnya: berhenti memantau sampai jari diangkat. */
    data object Abandon : FullDragFrame

    data class Drag(
        val progress: Float,
        val haptic: Boolean,
    ) : FullDragFrame
}

sealed interface FullDragRelease {
    data object None : FullDragRelease

    /** [velocity] progres/dtk; lanjutkan pegas ke 0 lalu lepas layar. */
    data class Close(val velocity: Float) : FullDragRelease

    /** Kembali penuh. */
    data class Stay(val velocity: Float) : FullDragRelease
}

/**
 * Seret ke bawah dari mana saja selama konten berada di posisi paling atas. [travel] dalam satuan yang sama dengan
 * posisi jari (dp). [down] diberi tahu bila sentuhan dimulai di area yang punya gestur sendiri ([blocked]: seek bar,
 * sheet bersarang, daftar yang sudah tergulir).
 */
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

    /** [currentProgress] = progres lapisan saat ini (bisa <1 bila masih naik); [contentAtTop] = isi tak tergulir. */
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

/**
 * Tujuan tutup sampul: bila lagu berganti selagi terbuka, sampul kembali ke mini player/disc yang SEKARANG, bukan ke
 * thumbnail daftar lama (legacy `measureGeometry` saat `closing`).
 */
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
