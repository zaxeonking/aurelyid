package com.musicverse.shared.playerui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/*
 * Kartu mini -> disc (gulungan): port `applyRoll` di legacy `MiniPlayer.tsx`. Murni (satuan dp), Compose hanya membaca
 * angkanya di fase gambar. Satu angka [e] (0 = kartu utuh, 1 = disc di pojok sisi `dir`) menggerakkan dua hal:
 *  - bentuk kartu dipotong (clip-path `inset(..) round r`) mengerut ke pojok tempat disc menempel, isinya memudar;
 *  - disc pratinjau lahir dari sampul kecil di kartu, membesar jadi lingkaran lalu meroda ke pojok (satu putaran penuh
 *    per ~keliling) dan mendarat di sudut 0 supaya serah-terima ke disc asli tidak melompat.
 */

/** Jarak (dp) bayangan kartu belum terpotong di awal gerakan. */
const val MINI_ROLL_SHADOW_PAD: Float = 48f

/** Radius sudut kartu saat klip mulai (dp). */
const val MINI_ROLL_START_RADIUS: Float = 24f

/** Kurva halus legacy `smooth` (smoothstep). */
fun miniSmooth(t: Float): Float {
    val c = clamp01(t)
    return c * c * (3f - 2f * c)
}

/** Selisih tiap sisi klip dari tepi kartu (dp, boleh negatif = melebar) dan radius sudut. */
data class MiniRollClip(
    val top: Float,
    val right: Float,
    val bottom: Float,
    val left: Float,
    val radius: Float,
)

/** Klip kartu untuk progres [e]; [w]/[h] = ukuran kartu (dp), [dir] +1 = disc di kanan, -1 = kiri. Hanya untuk e > 0. */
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
    // Awal gerakan: dari -48 (bayangan belum terpotong) ke 0 dengan cepat, baru kemudian menyempit.
    fun inset(target: Float): Float =
        if (p <= 0.1f) -MINI_ROLL_SHADOW_PAD * (1f - p / 0.1f) else target * miniSmooth((p - 0.1f) / 0.9f)
    val radius = MINI_ROLL_START_RADIUS + (BUBBLE_SIZE / 2f - MINI_ROLL_START_RADIUS) * miniSmooth(p)
    return MiniRollClip(inset(discTop), inset(discRight), inset(0f), inset(discLeft), radius)
}

/** Isi kartu memudar bertahap (mulai agak awal, tuntas sebelum klip habis). */
fun miniRollCardAlpha(e: Float): Float = if (e <= 0.3f) 1f else 1f - miniSmooth((e - 0.3f) / 0.55f)

/** Sampul asli di kartu: hilang cepat (disc pratinjau yang membawanya). */
fun miniRollCoverAlpha(e: Float): Float = if (e <= 0f) 1f else max(0f, 1f - e / 0.05f)

/** Keadaan satu frame disc pratinjau. Posisi (dp) relatif ke pojok kiri-bawah dock; [scale] terhadap [BUBBLE_SIZE]. */
data class MiniRollDisc(
    val x: Float,
    val y: Float,
    val scale: Float,
    val alpha: Float,
    val rotationDeg: Float,
    /** 0..1: sampul persegi-bulat -> lingkaran (dan inset sampul ke dalam cincin). */
    val grow: Float,
    val chromeAlpha: Float,
    val ringAlpha: Float,
    val holeAlpha: Float,
    /** Bagian cincin progres lagu yang sudah tergambar (0..1), dikalikan posisi lagu oleh pemanggil. */
    val ringReveal: Float,
)

/**
 * Disc pratinjau untuk progres [e]. [w]/[h] = ukuran kartu (dp); ([cx], [cy]) = pusat sampul kecil relatif ke pojok
 * kiri-atas kartu; [cw] = lebar sampul (dp).
 */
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
    // Dua tahap: (1) sampul ikut terbawa sambil membesar jadi lingkaran, (2) lalu meroda ke pojok.
    val grow = miniSmooth(p / 0.4f)
    val roll = miniSmooth((p - 0.25f) / 0.75f)
    val travel = 0.18f * grow + 0.82f * roll
    val startLeft = cx - BUBBLE_SIZE / 2f
    val endLeft = if (dir > 0) max(0f, w - BUBBLE_SIZE) else 0f
    val x = startLeft + (endLeft - startLeft) * travel
    val y = (cy + BUBBLE_SIZE / 2f - h) * (1f - travel)
    val s0 = if (cw > 0f) cw / BUBBLE_SIZE else 1f
    // Putaran penuh berbanding jarak tempuh, berakhir tepat di kelipatan 360.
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

/** Kotak kosong tempat sampul di kartu (legacy `data-mini-slot`): alfa dan skala. */
data class MiniSlot(
    val alpha: Float,
    val scale: Float,
)

/**
 * Selama sampul dibawa disc ke pojok, kotaknya dikosongkan dan kotak kosong itu mengecil sambil memudar bersama kartu
 * (legacy `applyCoverSlot`). Tak terlihat saat [e] <= 0.
 */
fun miniRollSlot(e: Float): MiniSlot =
    if (e <= 0f) {
        MiniSlot(0f, 1f)
    } else {
        MiniSlot(min(1f, e / 0.05f) * (1f - miniSmooth((e - 0.3f) / 0.5f)), 1f - 0.4f * miniSmooth(e / 0.7f))
    }
