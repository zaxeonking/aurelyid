package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track

/** Batas panjang antrean yang disimpan (`MAX_QUEUE`, `playerSession.ts`). */
const val MAX_SAVED_QUEUE: Int = 500

/**
 * Sesi pemutar tersimpan (`SavedSession`): antrean, lagu aktif, urutan acak, dan posisi, supaya bertahan saat app
 * ditutup. Dipulihkan sebagai keadaan "dijeda" (tidak ada audio dimuat; Play meminta URL baru).
 */
data class SavedSession(
    val queue: List<Track>,
    /** Selalu menunjuk ke dalam [queue]. */
    val index: Int,
    /** Sudah divalidasi sebagai permutasi 0 until queue.size, atau null. */
    val shuffleOrder: List<Int>?,
    /** Detik. 0 bila tak ada posisi yang cocok dengan lagu aktif. Pecahan dipertahankan (legacy menulis bulat). */
    val positionSeconds: Double,
)

/** Padanan `isValidIndex`: indeks bilangan bulat di dalam `0 until size`. */
fun isValidIndex(
    size: Int,
    index: Int?,
): Boolean = index != null && index >= 0 && index < size

/**
 * Padanan `isOrderUsable`: urutan acak boleh dipakai bila panjangnya sama dengan antrean dan memuat [index].
 * SENGAJA hanya itu (seperti legacy): isi tidak diperiksa sebagai permutasi di sini; pembaca sesi memvalidasinya.
 */
fun isOrderUsable(
    order: List<Int>?,
    length: Int,
    index: Int?,
): Boolean = order != null && order.size == length && index != null && order.contains(index)

/** Hasil [windowForSave]. */
data class SaveWindow(
    val queue: List<Track>,
    val index: Int,
    val shuffleOrder: List<Int>?,
)

/**
 * Bagian PEMANGKASAN dari `savePlayerQueue` (penulisnya = Fase 10): antrean > [MAX_SAVED_QUEUE] dipangkas menjadi
 * jendela di sekitar lagu aktif, indeks disesuaikan, dan urutan acak DIBUANG. Selain itu masukan dipakai apa adanya.
 */
fun windowForSave(
    queue: List<Track>,
    index: Int,
    shuffleOrder: List<Int>?,
): SaveWindow {
    if (queue.size <= MAX_SAVED_QUEUE) return SaveWindow(queue, index, shuffleOrder)
    val start = maxOf(0, minOf(index - MAX_SAVED_QUEUE / 2, queue.size - MAX_SAVED_QUEUE))
    return SaveWindow(queue.subList(start, start + MAX_SAVED_QUEUE).toList(), index - start, null)
}
