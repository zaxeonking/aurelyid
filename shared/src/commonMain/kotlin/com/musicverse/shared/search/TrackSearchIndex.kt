package com.musicverse.shared.search

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.domain.track.Track

/**
 * Lagu + posisi aslinya di daftar + teks pencarian yang sudah dinormalisasi (legacy `SearchableTrack`,
 * `utils/trackSearch.ts`). [index] aman dipakai sebagai indeks antrean walau daftar sedang disaring.
 */
data class IndexedTrack(
    val track: Track,
    val index: Int,
    val haystack: String,
)

/**
 * `buildSearchIndex`: teks pencarian = judul + artis + album; [includeAlbum] = false hanya judul + artis (halaman Cari
 * dan "Semua lagu" mematikannya).
 */
fun buildSearchIndex(
    tracks: List<Track>,
    includeAlbum: Boolean = true,
): List<IndexedTrack> =
    tracks.mapIndexed { index, track ->
        val text =
            if (includeAlbum) {
                "${track.title} ${track.artistText} ${track.album}"
            } else {
                "${track.title} ${track.artistText}"
            }
        IndexedTrack(track, index, normalizeSearchText(text))
    }

/** `filterSearchIndex`: SETIAP kata kunci harus ditemukan (urutan bebas); urutan dan [IndexedTrack.index] asli tetap. */
fun filterSearchIndex(
    entries: List<IndexedTrack>,
    query: String,
): List<IndexedTrack> {
    val terms = normalizeSearchText(query).split(' ').filter { it.isNotEmpty() }
    if (terms.isEmpty()) return entries
    return entries.filter { entry -> terms.all { term -> entry.haystack.contains(term) } }
}
