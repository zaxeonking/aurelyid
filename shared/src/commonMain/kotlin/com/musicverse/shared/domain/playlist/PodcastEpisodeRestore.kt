package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.search.PODCAST_APPLE_ID_MARK
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX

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

/**
 * Id `ytpod:` episode dari tautan sumbernya: `youtube.com/watch?v=<id>` -> `ytpod:<id>`, tautan Apple Podcasts
 * `...?i=<trackId>` -> `ytpod:apple.<trackId>`. Null bila tautan bukan salah satunya.
 *
 * Perlu karena tiap lagu yang masuk playlist diberi id baru `<acak>-track` ([copyForPlaylist]), jadi awalan `ytpod:`
 * HILANG dari episode di playlist. Tanpa awalan itu unduhan memakai aturan LAGU (bukan podcast) dan pertanyaan
 * "unduh videonya juga?" tidak muncul.
 */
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

/** [this] dengan id `ytpod:` dipulihkan dari tautannya; tak berubah bila sudah `ytpod:` atau tautannya tak dikenali. */
fun Track.asPodcastEpisode(): Track {
    if (isPodcastEpisodeTrack(this)) return this
    val restored = podcastEpisodeIdFromUrl(externalUrl) ?: return this
    return copy(id = TrackId(restored))
}

/**
 * [tracks] dengan setiap episode yang identitasnya ([trackIdentity]) ada di [knownIdentities] dikembalikan ke id `ytpod:`.
 * Lagu biasa (identitas tak dikenal) tidak disentuh, walau tautannya kebetulan tautan YouTube.
 */
fun restorePodcastEpisodes(
    tracks: List<Track>,
    knownIdentities: Set<String>,
): List<Track> =
    tracks.map { t ->
        if (isPodcastEpisodeTrack(t) || trackIdentity(t) !in knownIdentities) t else t.asPodcastEpisode()
    }
