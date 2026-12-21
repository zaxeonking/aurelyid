package com.musicverse.shared.domain.lyrics

import kotlin.math.max

/** Mundur sedikit dari baris yang cocok supaya kalimat sebelumnya ikut terdengar. */
const val LYRIC_JUMP_LEAD_IN_S: Double = 2.0

/**
 * Posisi audio (detik) untuk mulai memutar saat hasil "Dari lirik" diketuk. [lineTimeSeconds] = waktu baris di data
 * lirik; [offset] = penyelarasan per lagu ([LyricOffset], positif = lirik maju).
 *
 * Pemutar menganggap baris aktif saat `waktuLirik + offset + LEAD_S >= waktuBaris` ([activeLineIndex]), jadi baris itu
 * terdengar di sekitar `waktuBaris - offset`. Offset positif = mulai lebih awal, negatif = lebih lambat. Tidak pernah
 * negatif.
 */
fun lyricJumpSeconds(
    lineTimeSeconds: Double,
    offset: Double = 0.0,
    leadIn: Double = LYRIC_JUMP_LEAD_IN_S,
): Double {
    val safeOffset = if (offset.isFinite()) offset else 0.0
    val target = lineTimeSeconds - safeOffset - leadIn
    return if (target.isFinite()) max(0.0, target) else 0.0
}
