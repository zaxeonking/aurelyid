package id.my.aurely.shared.home

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX

const val HOME_TOP_ARTISTS = 10

data class TopArtist(
    val name: String,
    val count: Int,
)

fun splitArtists(artists: String): List<String> = artists.split(',').map { it.trimJs() }.filter { it.isNotEmpty() }

fun topArtistsOf(
    log: List<PlayLogEntry>,
    top: Int = HOME_TOP_ARTISTS,
): List<TopArtist> {
    val counts = LinkedHashMap<String, Int>()
    for (entry in log) {
        for (name in splitArtists(entry.track.artistText)) counts[name] = (counts[name] ?: 0) + 1
    }
    return counts.entries
        .map { TopArtist(it.key, it.value) }
        .sortedByDescending { it.count }
        .take(top)
}

fun podcastArtistsOf(
    log: List<PlayLogEntry>,
    episodeIdentities: Set<String>,
): Map<String, String?> {
    val out = LinkedHashMap<String, String?>()
    for (entry in log.sortedByDescending { it.at }) {
        val track = entry.track
        val episode = track.id.value.startsWith(PODCAST_TRACK_PREFIX) || trackIdentity(track) in episodeIdentities
        if (!episode) continue
        val cover = track.coverUrl?.takeIf { it.isNotBlank() }
        for (name in splitArtists(track.artistText)) {
            if (!out.containsKey(name) || (out[name] == null && cover != null)) out[name] = cover
        }
    }
    return out
}
