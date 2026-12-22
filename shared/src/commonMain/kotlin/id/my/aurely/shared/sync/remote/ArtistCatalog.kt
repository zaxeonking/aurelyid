package id.my.aurely.shared.sync.remote

import id.my.aurely.shared.search.artistNameKey
import id.my.aurely.shared.sync.RemoteTrack

internal const val MAX_ARTIST_RELEASES = 120

internal const val MAX_RELEASE_FAILURES = 3

internal fun mergeArtistSongs(
    top: List<RemoteTrack>,
    releases: List<List<RemoteTrack>>,
    artistName: String,
): List<RemoteTrack> {
    val artistKey = artistNameKey(artistName)
    val all = releases.flatten()
    val matching =
        if (artistKey.isEmpty()) all else all.filter { artistNameKey(it.track.artistText).contains(artistKey) }
    val fromReleases = if (matching.isEmpty()) all else matching

    val seenIds = HashSet<String>()
    val seenTitles = HashSet<String>()
    val out = ArrayList<RemoteTrack>()
    for (t in top + fromReleases) {
        val titleKey = artistNameKey(t.track.title) + "|" + artistNameKey(t.track.artistText.substringBefore(','))
        if (!seenIds.add(t.providerId)) continue
        if (!seenTitles.add(titleKey)) continue
        out.add(t)
    }
    return out
}
