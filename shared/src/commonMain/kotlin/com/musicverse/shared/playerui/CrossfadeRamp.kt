package com.musicverse.shared.playerui

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * Ramp volume pergantian lagu (§1.1, `useAudioPlayerController.crossfadeStep`). HANYA keputusan dan kurva: mesin
 * dua-pemutar yang memuat lagu berikutnya dan menerapkan gain adalah pekerjaan engine (belum ada, lihat dokumen).
 */
/** Crossfade mati tetapi lagu berikutnya sudah dimuat: tumpang-tindih singkat (nyaris tanpa jeda). */
const val GAPLESS_FADE_S: Double = 0.6
const val GAPLESS_TRIGGER_S: Double = 1.0

/** Pemudaran akhir lagu untuk sleep timer "akhir lagu". */
const val TRACK_END_FADE_S: Double = 8.0

/** Sisa detik sebelum pindah, di bawah ini pemicu tidak lagi dicoba (lagu hampir habis, alur normal `ended`). */
const val CROSSFADE_MIN_REMAINING_S: Double = 0.2

/** Gain akhir lagu: penuh sampai [TRACK_END_FADE_S] terakhir, lalu turun kuadratik ke 0. */
fun trackEndGain(remainingS: Double): Double =
    if (remainingS >= TRACK_END_FADE_S) 1.0 else max(0.0, remainingS / TRACK_END_FADE_S).pow(2)

/** Panjang fade: crossfade [fadeSetting] detik, atau [GAPLESS_FADE_S]; lagu pendek tidak dimakan lebih dari sepertiga. */
fun fadeLengthS(
    fadeSetting: Int,
    duration: Double,
): Double = min(if (fadeSetting > 0) fadeSetting.toDouble() else GAPLESS_FADE_S, duration / 3)

/** Sisa detik saat peralihan dimulai: sepanjang fade bila crossfade menyala; selain itu sesaat sebelum selesai. */
fun switchAtRemainingS(
    fadeSetting: Int,
    duration: Double,
): Double = if (fadeSetting > 0) fadeLengthS(fadeSetting, duration) else min(GAPLESS_TRIGGER_S, duration / 3)

/** Peralihan harus dimulai: pemicu dalam jendela (sisa <= switchAt), belum sangat dekat ke ujung. */
fun shouldStartSwitch(
    remainingS: Double,
    fadeSetting: Int,
    duration: Double,
): Boolean = remainingS <= switchAtRemainingS(fadeSetting, duration) && remainingS > CROSSFADE_MIN_REMAINING_S

/** Lagu berikutnya mulai dimuat bila sisa waktu <= jendela peralihan + [leadS] (muat lebih awal). */
fun shouldPreload(
    remainingS: Double,
    fadeSetting: Int,
    duration: Double,
    leadS: Double,
): Boolean {
    val at = switchAtRemainingS(fadeSetting, duration)
    return remainingS <= at + leadS && remainingS > CROSSFADE_MIN_REMAINING_S
}

/** Gain pasangan (keluar, masuk) pada kemajuan fade [t] 0..1; daya-sama supaya total tak terdengar turun di tengah. */
fun crossfadeGains(t: Double): Pair<Double, Double> {
    val x = t.coerceIn(0.0, 1.0)
    return kotlin.math.cos(x * kotlin.math.PI / 2) to kotlin.math.sin(x * kotlin.math.PI / 2)
}

/** Kemajuan fade 0..1 dari sisa detik lagu keluar. */
fun fadeProgress(
    remainingS: Double,
    fadeLength: Double,
): Double = if (fadeLength <= 0.0) 1.0 else (1.0 - remainingS / fadeLength).coerceIn(0.0, 1.0)
