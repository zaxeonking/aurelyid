package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.mapper.playlistTrackId
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.domain.track.extractSpotifyTrackLink
import id.my.aurely.shared.domain.track.isSafeHttpUrl

const val MAX_RELATED_IN_PLAYLIST = 9

private const val MAX_SLUG_LENGTH = 60
private const val UNTITLED_TRACK = "Untitled song"
private val NON_SLUG_RUN = Regex("[^a-z0-9]+")
private val SLUG_EDGE_DASHES = Regex("^-+|-+\$")

private fun songHash(
    url: String,
    title: String,
    artist: String,
): String = "$url|$title|$artist".hashCode().toUInt().toString(16)

fun buildSearchPlaylist(
    query: String,
    top: PlaybackMetadata,
    related: List<PlaybackMetadata> = emptyList(),
): RemotePlaylist {
    val trackLink = extractSpotifyTrackLink(query)
    val title = top.title.trimJs().ifEmpty { if (trackLink != null) UNTITLED_TRACK else query }
    val sourceUrl = top.spotifyUrl?.takeIf { isSafeHttpUrl(it) }
    val url = trackLink ?: sourceUrl ?: "https://open.spotify.com/search/${encodeUriComponent(title)}"

    val slug =
        normalizeSearchText(query)
            .replace(NON_SLUG_RUN, "-")
            .replace(SLUG_EDGE_DASHES, "")
            .take(MAX_SLUG_LENGTH)
    val id =
        if (trackLink != null) {
            "lagu-${extractSpotifyTrackId(trackLink) ?: "track"}"
        } else {
            "cari-${slug.ifEmpty { "lagu" }}"
        }

    val topTrack =
        Track(
            id =
                if (extractSpotifyTrackId(url) != null) {
                    playlistTrackId(0, url)
                } else {
                    TrackId("0-track-${songHash(url, title, top.artistText)}")
                },
            title = title,
            artistText = top.artistText,
            album = top.album,
            durationSeconds = top.durationSeconds,
            coverUrl = top.coverUrl,
            externalUrl = url,
            isrc = null,
        )

    val topKey = normalizeSearchText("$title ${top.artistText}")
    val topId = extractSpotifyTrackId(url)
    val seen = hashSetOf(topKey)
    val extra = ArrayList<Track>()
    related.forEachIndexed { index, meta ->
        val key = normalizeSearchText("${meta.title} ${meta.artistText}")
        val link = meta.spotifyUrl
        val metaId = link?.let { extractSpotifyTrackId(it) }
        val skip =
            meta.title.trimJs().isEmpty() ||
                key in seen ||
                (metaId != null && metaId == topId) ||
                !isSafeHttpUrl(link)
        if (skip) return@forEachIndexed
        seen += key
        extra +=
            Track(
                id = TrackId("r$index-${metaId ?: "track-${songHash(link.orEmpty(), meta.title, meta.artistText)}"}"),
                title = meta.title,
                artistText = meta.artistText,
                album = meta.album,
                durationSeconds = meta.durationSeconds,
                coverUrl = meta.coverUrl,
                externalUrl = link,
                isrc = null,
            )
    }

    return RemotePlaylist(
        id = id,
        url = query,
        title = if (trackLink != null) title else "Search results: $query",
        coverUrl = top.coverUrl,
        author = null,
        tracks = listOf(topTrack),
        kind = PlaylistKind.SearchResult,
        related = extra.take(MAX_RELATED_IN_PLAYLIST),
    )
}
