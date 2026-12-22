package id.my.aurely.shared.domain.history

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.extractSpotifyTrackId

const val MAX_RECENT_PLAYS = 20

const val MAX_PLAY_LOG_ENTRIES = 1500

data class RecentPlay(
    val track: Track,
    val playedAt: Long,
    val playlistId: String?,
    val playlistTitle: String?,
)

data class PlayLogEntry(
    val track: Track,
    val at: Long,
    val fromNativeJournal: Boolean,
)

fun recentKey(track: Track): String {
    val spotifyId = track.externalUrl?.let { extractSpotifyTrackId(it) }
    return spotifyId ?: "${track.title.trimJs().lowercase()}|${track.artistText.trimJs().lowercase()}"
}
