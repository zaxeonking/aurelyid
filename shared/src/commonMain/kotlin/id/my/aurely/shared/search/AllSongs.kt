package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.extractSpotifyTrackId

private fun songKey(track: Track): String {
    val spotifyId = track.externalUrl?.let { extractSpotifyTrackId(it) }
    return if (spotifyId != null) "sp:$spotifyId" else "tx:${normalizeSearchText("${track.title}|${track.artistText}")}"
}

fun collectAllSongs(sources: List<List<Track>>): List<Track> {
    val seenSongs = HashSet<String>()
    val usedIds = HashSet<String>()
    val result = ArrayList<Track>()
    for (list in sources) {
        for (track in list) {
            if (track.title.trimJs().isEmpty()) continue
            if (!seenSongs.add(songKey(track))) continue
            var id = track.id.value
            var n = 2
            while (id in usedIds) {
                id = "${track.id.value}~$n"
                n++
            }
            usedIds += id
            result += if (id == track.id.value) track else track.copy(id = TrackId(id))
        }
    }
    return result
}
