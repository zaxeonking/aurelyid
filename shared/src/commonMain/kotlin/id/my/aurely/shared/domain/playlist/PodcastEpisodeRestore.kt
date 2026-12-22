package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.search.PODCAST_APPLE_ID_MARK
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{6,20}")

private fun queryParam(
    url: String,
    name: String,
): String? {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return null
    for (part in query.split('&')) {
        if (part.substringBefore('=') == name) return part.substringAfter('=', "").ifEmpty { null }
    }
    return null
}

fun podcastEpisodeIdFromUrl(url: String?): String? {
    val u = url?.trim().orEmpty()
    if (u.isEmpty()) return null
    if ("youtube.com/watch" in u) {
        val v = queryParam(u, "v")
        if (v != null && VIDEO_ID.matches(v)) return PODCAST_TRACK_PREFIX + v
    }
    if ("podcasts.apple.com" in u || "itunes.apple.com" in u) {
        val i = queryParam(u, "i")
        if (i != null && i.all { it in '0'..'9' }) return PODCAST_TRACK_PREFIX + PODCAST_APPLE_ID_MARK + i
    }
    return null
}

fun Track.asPodcastEpisode(): Track {
    if (isPodcastEpisodeTrack(this)) return this
    val restored = podcastEpisodeIdFromUrl(externalUrl) ?: return this
    return copy(id = TrackId(restored))
}

fun restorePodcastEpisodes(
    tracks: List<Track>,
    knownIdentities: Set<String>,
): List<Track> =
    tracks.map { t ->
        if (isPodcastEpisodeTrack(t) || trackIdentity(t) !in knownIdentities) t else t.asPodcastEpisode()
    }
