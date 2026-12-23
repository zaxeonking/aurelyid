package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.core.text.isJsWhitespace
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX

const val MAX_USER_PLAYLISTS = Int.MAX_VALUE
const val MAX_USER_PLAYLIST_TRACKS = Int.MAX_VALUE
const val MAX_USER_PLAYLIST_NAME = 60

const val USER_PLAYLIST_ID_PREFIX = "my-"

const val LIKED_ID = "my-liked"
const val LIKED_NAME = "Liked Songs"

fun isLikedId(id: String): Boolean = id == LIKED_ID

const val LIKED_PODCASTS_ID = "my-liked-podcasts"
const val LIKED_PODCASTS_NAME = "Liked Podcasts"

fun isLikedPodcastsId(id: String): Boolean = id == LIKED_PODCASTS_ID

fun isBuiltInPlaylistId(id: String): Boolean = id == LIKED_ID || id == LIKED_PODCASTS_ID

fun isLikedPlaylistId(id: String): Boolean = isBuiltInPlaylistId(id)

fun isPodcastEpisodeTrack(track: Track): Boolean = track.id.value.startsWith(PODCAST_TRACK_PREFIX)

const val PODCAST_EPISODES_KEY = "mv2:podcastEpisodes:v1"

const val MAX_PODCAST_EPISODE_MARKS = 3000

fun likedIdFor(track: Track): String = if (isPodcastEpisodeTrack(track)) LIKED_PODCASTS_ID else LIKED_ID

data class UserPlaylist(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val tracks: List<Track>,
    val sourceId: String? = null,
    val pinned: Boolean = false,
)

fun cleanPlaylistName(raw: String): String? {
    val collapsed = StringBuilder(raw.length)
    var pendingSpace = false
    for (c in raw) {
        if (c.isJsWhitespace()) {
            pendingSpace = true
        } else {
            if (pendingSpace && collapsed.isNotEmpty()) collapsed.append(' ')
            collapsed.append(c)
            pendingSpace = false
        }
    }
    val name = collapsed.toString().take(MAX_USER_PLAYLIST_NAME).trimEnd { it.isJsWhitespace() }
    return name.ifEmpty { null }
}

fun ensureLiked(
    list: List<UserPlaylist>,
    nowMs: Long,
): List<UserPlaylist> {
    val liked = list.firstOrNull { it.id == LIKED_ID }
    val rest = list.filter { it.id != LIKED_ID }
    val head =
        liked?.copy(name = LIKED_NAME)
            ?: UserPlaylist(LIKED_ID, LIKED_NAME, createdAt = nowMs, updatedAt = nowMs, tracks = emptyList())
    return listOf(head) + rest
}

fun trackIdentity(track: Track): String = trackIdentity(track.id.value, track.externalUrl)

fun trackIdentity(
    trackId: String,
    externalUrl: String?,
): String {
    val url = externalUrl ?: return trackId
    return extractSpotifyTrackId(url) ?: url
}

fun ensureLikedPodcasts(
    list: List<UserPlaylist>,
    nowMs: Long,
): List<UserPlaylist> {
    val first = list.indexOfFirst { it.id == LIKED_PODCASTS_ID }
    if (first >= 0) {
        val renamed = list[first].copy(name = LIKED_PODCASTS_NAME, pinned = false)
        return list.filterIndexed { i, p -> p.id != LIKED_PODCASTS_ID || i == first }.map { if (it.id == LIKED_PODCASTS_ID) renamed else it }
    }
    val fresh = UserPlaylist(LIKED_PODCASTS_ID, LIKED_PODCASTS_NAME, createdAt = nowMs, updatedAt = nowMs, tracks = emptyList())
    val at = if (list.firstOrNull()?.id == LIKED_ID) 1 else 0
    return list.take(at) + fresh + list.drop(at)
}

data class UserPlaylistSummary(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceId: String? = null,
    val pinned: Boolean = false,
    val trackCount: Int,
    val covers: List<String> = emptyList(),
)

fun UserPlaylist.toSummary(): UserPlaylistSummary =
    UserPlaylistSummary(
        id, name, createdAt, updatedAt, sourceId, pinned, tracks.size,
        tracks.asSequence().mapNotNull { it.coverUrl }.take(4).toList(),
    )

fun UserPlaylistSummary.withTracks(tracks: List<Track>): UserPlaylist =
    UserPlaylist(id, name, createdAt, updatedAt, tracks, sourceId, pinned)
