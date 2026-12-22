package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.domain.track.Track

data class IndexedTrack(
    val track: Track,
    val index: Int,
    val haystack: String,
)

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

fun filterSearchIndex(
    entries: List<IndexedTrack>,
    query: String,
): List<IndexedTrack> {
    val terms = normalizeSearchText(query).split(' ').filter { it.isNotEmpty() }
    if (terms.isEmpty()) return entries
    return entries.filter { entry -> terms.all { term -> entry.haystack.contains(term) } }
}
