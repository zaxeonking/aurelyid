package com.musicverse.shared.domain.audio

import com.musicverse.shared.core.text.jsRound
import kotlin.math.abs
import kotlin.math.max

/**
 * Deteksi cuplikan/versi lain dari durasi audio SEBENARNYA (`utils/clipDetect.ts`). Murni angka, tanpa platform.
 * Durasi di metadata API tidak dipercaya untuk ini (sering durasi lagu asli): yang dibandingkan adalah durasi berkas.
 * `createClipGuard` legacy (pemeriksa satu kali per lagu yang dimuat) milik pemutar dan tidak dibawa ke sini.
 */

/** Audio sepanjang ini (detik) atau kurang dianggap kandidat klip. */
const val CLIP_MAX_S: Double = 35.0

/** Selisih minimal dengan durasi yang diharapkan agar audio sependek [CLIP_MAX_S] dianggap klip. */
const val CLIP_MIN_GAP_S: Double = 20.0

/** Audio di bawah rasio ini dari durasi lagu (dengan selisih >= [CLIP_FAR_GAP_S]) dianggap salah lagu/cuplikan. */
const val CLIP_MAX_RATIO: Double = 0.6
const val CLIP_FAR_GAP_S: Double = 45.0

/** Selisih maksimum (detik) antara durasi berkas dan lagu di playlist; hanya pembulatan dan padding encoder. */
const val STRICT_DIFF_S: Double = 1.5

/** Persentase toleransi: tidak ada (0), durasi harus sama dengan playlist. */
const val STRICT_DIFF_RATIO: Double = 0.0

/** Tanpa durasi acuan dari playlist, berkas sependek ini (detik) atau kurang ditolak. */
const val STRICT_MIN_UNKNOWN_S: Double = 60.0

/** Batas kecocokan sedang untuk [durationFit] (detik). */
private const val FIT_HALF_S = 5.0

private fun usable(value: Double): Boolean = value.isFinite() && value > 0.0

/**
 * Padanan `isLikelyClip`: audio yang termuat ([actual], detik) BUKAN lagu yang ada di playlist ([expected]):
 * klip, lagu lain, atau versi lain. Salah satu null atau [actual] tak valid -> false.
 */
fun isLikelyClip(
    actual: Double?,
    expected: Double?,
): Boolean {
    if (actual == null || expected == null) return false
    if (!actual.isFinite() || actual <= 0.0) return false
    val gap = expected - actual
    if (actual <= CLIP_MAX_S && gap >= CLIP_MIN_GAP_S) return true
    if (actual < expected * CLIP_MAX_RATIO && gap >= CLIP_FAR_GAP_S) return true
    return strictDurationProblem(actual, expected) != null
}

/** Padanan `durationFit`: 1 = selisih <= 1,5 dtk; 0,5 = <= 5 dtk; selebihnya 0; null bila ada yang tak diketahui. */
fun durationFit(
    actual: Double?,
    expected: Double?,
): Double? {
    if (actual == null || expected == null || !usable(actual) || !usable(expected)) return null
    val diff = abs(actual - expected)
    return when {
        diff <= STRICT_DIFF_S -> 1.0
        diff <= FIT_HALF_S -> 0.5
        else -> 0.0
    }
}

/**
 * Padanan `strictDurationProblem`: dua arah (lebih pendek DAN lebih panjang ditolak). null = lolos; selain itu
 * alasan penolakan. [actual] tak terbaca TIDAK lolos di sini (pemanggil memverifikasi dengan cara lain).
 */
fun strictDurationProblem(
    actual: Double?,
    expected: Double?,
): String? {
    if (actual == null || !actual.isFinite() || actual <= 0.0) return "The file duration cannot be read."
    if (expected == null || !expected.isFinite() || expected <= 0.0) {
        if (actual > STRICT_MIN_UNKNOWN_S) return null
        return "The file is only ${jsRound(actual)} s long, likely a preview clip."
    }
    val diff = abs(actual - expected)
    val tolerance = max(STRICT_DIFF_S, expected * STRICT_DIFF_RATIO)
    if (diff <= tolerance) return null
    return "Audio length (${jsRound(actual)} s) differs by ${jsRound(diff)} s from the playlist song " +
        "(${jsRound(expected)} s)."
}

/** Podcast: durasi sumber hanya perkiraan metadata (iklan dinamis, potongan intro), jadi toleransinya persentase, bukan 1,5 dtk. */
const val PODCAST_DRIFT_FRACTION: Double = 0.05
const val PODCAST_DRIFT_MIN_S: Double = 5.0

/** Toleransi selisih durasi (detik) untuk episode podcast berdurasi [expected]: paling kecil 5 dtk, selebihnya 5%. */
fun podcastDurationTolerance(expected: Double): Double = max(PODCAST_DRIFT_MIN_S, expected * PODCAST_DRIFT_FRACTION)

/**
 * Padanan [isLikelyClip] untuk episode podcast: hanya audio yang JELAS terpotong/cuplikan yang dianggap klip
 * (sangat pendek, atau di bawah 60% durasi dengan selisih >= 45 dtk). Selisih kecil seperti 2-3 menit dari iklan
 * dinamis tidak lagi menolak episode utuh (dulu: toleransi 1,5 dtk membuat episode yang tersedia di YT Music "tidak bisa diputar").
 */
fun isLikelyPodcastClip(
    actual: Double?,
    expected: Double?,
): Boolean {
    if (actual == null || expected == null) return false
    if (!actual.isFinite() || actual <= 0.0 || !expected.isFinite() || expected <= 0.0) return false
    val gap = expected - actual
    if (actual <= CLIP_MAX_S && gap >= CLIP_MIN_GAP_S) return true
    return actual < expected * CLIP_MAX_RATIO && gap >= CLIP_FAR_GAP_S
}

/** Padanan [durationFit] untuk podcast: 1 = dalam toleransi, 0,5 = sampai 2x toleransi, selebihnya 0; null bila tak diketahui. */
fun podcastDurationFit(
    actual: Double?,
    expected: Double?,
): Double? {
    if (actual == null || expected == null || !usable(actual) || !usable(expected)) return null
    val diff = abs(actual - expected)
    val tol = podcastDurationTolerance(expected)
    return when {
        diff <= tol -> 1.0
        diff <= tol * 2.0 -> 0.5
        else -> 0.0
    }
}

/** Padanan [strictDurationProblem] untuk podcast (null = lolos). Durasi acuan tak diketahui = lolos selama bukan klip. */
fun podcastDurationProblem(
    actual: Double?,
    expected: Double?,
): String? {
    if (actual == null || !actual.isFinite() || actual <= 0.0) return "The file duration cannot be read."
    if (expected == null || !expected.isFinite() || expected <= 0.0) {
        return if (actual > STRICT_MIN_UNKNOWN_S) null else "The file is only ${jsRound(actual)} s long, likely a preview clip."
    }
    if (isLikelyPodcastClip(actual, expected)) {
        return "Audio length (${jsRound(actual)} s) is far shorter than the episode (${jsRound(expected)} s)."
    }
    return null
}
