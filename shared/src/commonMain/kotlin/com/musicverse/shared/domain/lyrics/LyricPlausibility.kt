package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.trimJs

/** Jumlah minimum baris berisi agar lirik dianggap masuk akal (`MIN_LINES` di `wordLyrics.ts`). */
const val PLAUSIBLE_MIN_LINES = 3

/** Lirik yang berakhir lebih dari ini melewati durasi lagu dianggap lagu / versi lain (`MAX_OVERRUN_S`), detik. */
const val PLAUSIBLE_MAX_OVERRUN_S = 12.0

/**
 * Padanan `plausibleFor`: lirik yang masuk akal untuk lagu ini? Ditolak bila baris berisi (setelah `trim()` JS) kurang
 * dari [PLAUSIBLE_MIN_LINES]. Tanpa durasi ([durationSeconds] `null`) yang lolos jumlah baris langsung diterima.
 * Dengan durasi: akhir baris terakhir (`end`, kalau tidak ada waktu mulainya) <= durasi + [PLAUSIBLE_MAX_OVERRUN_S] dan
 * baris pertama dimulai <= durasi. Durasi NaN selalu ditolak (perbandingan tak pernah benar), tak hingga selalu lolos,
 * sama dengan legacy.
 *
 * Catatan T8: satuan waktu yang salah (detik dibaca milidetik) TIDAK terdeteksi di sini; lirik jadi ~1000x lebih
 * pendek dan tetap lolos.
 */
fun plausibleFor(
    lines: List<LyricLine>,
    durationSeconds: Double?,
): Boolean {
    if (lines.count { it.text.trimJs().isNotEmpty() } < PLAUSIBLE_MIN_LINES) return false
    if (durationSeconds == null) return true
    val last = lines.last()
    val lastTime = last.end ?: last.time
    return lastTime <= durationSeconds + PLAUSIBLE_MAX_OVERRUN_S && lines[0].time <= durationSeconds
}
