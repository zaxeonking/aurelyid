package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track

/** Antrean yang siap diputar: [tracks] + posisi lagu yang dimulai. */
data class ResolvedQueue(
    val tracks: List<Track>,
    val index: Int,
)

/** Lagu di antrean beserta indeksnya di antrean aslinya (bukan di tampilan terfilter/acak). */
data class IndexedTrack(
    val track: Track,
    val index: Int,
)

/**
 * Antrean untuk lagu yang dipilih pengguna (`resolveQueueForTrack` legacy **[K]**): SELURUH playlist aktif, bukan
 * daftar yang tampil setelah filter/pencarian. [indexHint] = posisi asli lagu di playlist (tidak terpengaruh filter);
 * dipercaya hanya bila id-nya cocok, selain itu dicari lewat id. Di luar playlist aktif = diputar sendirian.
 * [indexHint] membuat playlist yang memuat id ganda tetap memulai dari entri yang diketuk (bukan entri pertama).
 */
fun resolveQueueForTrack(
    playlist: List<Track>,
    track: Track,
    indexHint: Int,
): ResolvedQueue {
    if (playlist.getOrNull(indexHint)?.id == track.id) return ResolvedQueue(playlist, indexHint)
    val found = playlist.indexOfFirst { it.id == track.id }
    if (found != -1) return ResolvedQueue(playlist, found)
    return ResolvedQueue(listOf(track), 0)
}

/** Play All: semua lagu mulai dari yang pertama; null bila kosong. */
fun resolveQueueForPlayAll(tracks: List<Track>): ResolvedQueue? =
    if (tracks.isNotEmpty()) ResolvedQueue(tracks, 0) else null

/** "Berikutnya" menurut urutan putar (acak bila bisa dipakai) beserta indeks aslinya (`getUpcomingTracks`). */
fun upcomingTracks(
    queue: List<Track>,
    current: Int?,
    order: List<Int>?,
): List<IndexedTrack> {
    if (!isValidIndex(queue.size, current) || current == null) return emptyList()
    if (order != null && isOrderUsable(order, queue.size, current)) {
        return order.drop(order.indexOf(current) + 1).map { IndexedTrack(queue[it], it) }
    }
    return queue.drop(current + 1).mapIndexed { offset, track -> IndexedTrack(track, current + 1 + offset) }
}
