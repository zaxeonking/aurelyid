package com.musicverse.shared.playerui

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round

/*
 * Disc -> kartu mini: port `card-from-*` (tailwind.config.js) dan `runDiscFly` (MiniPlayer.tsx). Murni (dp, ms).
 *  - kartu dibuka dari lingkaran 72 dp di pojok disc ke bentuk penuh (clip-path), 460 ms, `cubic-bezier(0.32,0.72,0,1)`;
 *  - disc lebih dulu meroda ke arah sampul di kartu, lalu berubah bentuk (lingkaran -> bentuk sampul) dan mengecil
 *    sampai pas dengan sampul (600 ms), kemudian memudar 140 ms sementara sampul asli memudar masuk.
 */

const val MINI_FLY_MS: Float = 600f
const val MINI_FLY_TAIL_MS: Float = 140f
/** Lama kotak kosong sampul memudar keluar setelah disc mendarat. */
const val MINI_FLY_SLOT_OUT_MS: Float = 200f
const val MINI_FLY_TOTAL_MS: Float = MINI_FLY_MS + MINI_FLY_SLOT_OUT_MS
const val MINI_CARD_GROW_MS: Float = 460f

/** Padanan CSS `cubic-bezier(x1, y1, x2, y2)`: nilai y untuk waktu [t] (0..1). */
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
    // Bisection: x(s) monoton untuk kurva CSS yang sah (x1, x2 di 0..1).
    var lo = 0f
    var hi = 1f
    var s = x
    repeat(24) {
        s = (lo + hi) / 2f
        if (bx(s) < x) lo = s else hi = s
    }
    return by(s)
}

/** Kurva "mengendap" yang dipakai kartu: mulai cepat lalu pelan. */
fun miniSettle(t: Float): Float = cubicBezier(0.32f, 0.72f, 0f, 1f, t)

data class MiniCardGrow(
    val clip: MiniRollClip,
    val alpha: Float,
)

/**
 * Kartu tumbuh dari disc: [ms] sejak mulai; [dir] +1 = disc di kanan, -1 = kiri; [w]/[h] ukuran kartu (dp).
 * Klip dari `inset(100%-72 .. round 36)` ke `inset(-48 round 24)` (tidak memotong apa pun, bayangan utuh).
 * [offX]/[offY] (dp) = pergeseran disc dari posisi dasarnya saat dilepas (disc yang sedang diangkat): lingkaran awal
 * ikut di situ, bukan di pojok dasar, jadi kartu tumbuh dari tempat jari melepas.
 */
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
    // Alfa 0,4 -> 1 di 35% pertama (kurva yang sama per segmen keyframe).
    val alpha = 0.4f + 0.6f * miniSettle(t / 0.35f)
    return MiniCardGrow(clip, alpha)
}

/** Sampul asli di kartu: tersembunyi selama disc terbang, memudar masuk di [MINI_FLY_TAIL_MS] terakhir. */
fun miniFlyCoverAlpha(ms: Float): Float = clamp01((ms - MINI_FLY_MS) / MINI_FLY_TAIL_MS)

/**
 * Disc terbang. ([x0], [y0]) = posisi awal (pojok kiri-atas kotak disc 72 dp) dan ([x1], [y1]) = posisi akhir yang membuat
 * pusat disc tepat di pusat sampul, semuanya relatif ke tempat kotak disc diletakkan. [startAngle] = sudut piringan saat
 * dilepas, [cw] = lebar sampul di kartu. Mengembalikan keadaan yang sama dengan disc gulungan ([MiniRollDisc]): `grow`
 * 1 = lingkaran di dalam cincin, 0 = sampul penuh memenuhi kotak (lalu diskalakan jadi [cw]).
 */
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
    // Satu kurva mulus untuk geser dan putar (meroda = putaran sebanding jarak): kecepatan tidak pernah kembali ke 0.
    val glide = cubicBezier(0.3f, 0.1f, 0.2f, 1f, t)
    val dx = x1 - x0
    val dy = y1 - y0
    val turns = max(1, round(hypot(dx, dy) / (PI.toFloat() * BUBBLE_SIZE)).toInt())
    val rot = (if (dx < 0f) -1f else 1f) * 360f * turns
    // Mengecil + berubah bentuk mulai sedikit setelah bergerak (tunda 20%, lama 80%).
    val shape = cubicBezier(0.4f, 0f, 0.2f, 1f, (ms - 0.2f * MINI_FLY_MS) / (0.8f * MINI_FLY_MS))
    val spinT = cubicBezier(0.4f, 0f, 0.2f, 1f, ms / (0.8f * MINI_FLY_MS))
    val back = if (startAngle > 180f) 360f else 0f
    val s0 = if (cw > 0f) cw / BUBBLE_SIZE else 1f
    // Cincin dan lubang tengah memudar lebih dulu (35% pertama, ease-out).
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

/**
 * Kotak kosong tempat sampul selama disc terbang: membesar + memudar masuk di 55% pertama (kurva mengendap), bertahan,
 * lalu memudar keluar [MINI_FLY_SLOT_OUT_MS] setelah disc mendarat (sudah tertutup sampul).
 */
fun miniFlySlot(ms: Float): MiniSlot =
    if (ms < MINI_FLY_MS) {
        val p = miniSettle(ms / (MINI_FLY_MS * 0.55f))
        MiniSlot(p, 0.4f + 0.6f * p)
    } else {
        MiniSlot(1f - clamp01((ms - MINI_FLY_MS) / MINI_FLY_SLOT_OUT_MS), 1f)
    }
