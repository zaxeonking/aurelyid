package id.my.aurely.shared.library

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.track.PlaylistUrlValidation
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.validateSpotifyPlaylistUrl

const val SPOTIFY_PLAYLIST_URL_PREFIX = "https://open.spotify.com/playlist/"

fun refreshSourceOf(playlist: UserPlaylist): PlaylistUrlValidation.Valid? {
    if (isBuiltInPlaylistId(playlist.id)) return null
    val source = playlist.sourceId?.trimJs()?.takeIf { it.isNotEmpty() } ?: return null
    val valid = validateSpotifyPlaylistUrl(SPOTIFY_PLAYLIST_URL_PREFIX + source) as? PlaylistUrlValidation.Valid
    return valid?.takeIf { it.playlistId == source }
}

data class RefreshPlan(
    val fresh: List<Track>,
    val totalOnSpotify: Int,
)

fun planRefresh(
    existing: List<Track>,
    fetched: List<Track>,
): RefreshPlan {
    val known = HashSet<String>()
    for (track in existing) known.add(trackIdentity(track))
    val fresh = ArrayList<Track>()
    for (track in fetched) {
        if (known.add(trackIdentity(track))) fresh.add(track)
    }
    return RefreshPlan(fresh = fresh, totalOnSpotify = fetched.size)
}

fun refreshNotice(
    plan: RefreshPlan,
    result: BulkAddResult?,
): LibraryNotice {
    val added = if (plan.fresh.isEmpty()) 0 else result?.added ?: 0
    return if (added > 0) LibraryNotice.RefreshAdded(added) else LibraryNotice.RefreshUpToDate(plan.totalOnSpotify)
}

fun refreshErrorNotice(error: MvError): LibraryNotice? =
    when (error) {
        MvError.Cancelled -> null
        is MvError.Storage -> LibraryNotice.Failure(error.error)
        else -> LibraryNotice.ServerProblem
    }

class PlaylistRefresher(
    private val fetch: suspend (PlaylistUrlValidation.Valid) -> AppResult<RemotePlaylist>,
    private val add: suspend (playlistId: String, tracks: List<Track>) -> AppResult<BulkAddResult>,
    private val fillCovers: (suspend (playlistId: String, covers: Map<String, String>) -> Unit)? = null,
) {
    suspend fun refresh(playlist: UserPlaylist): LibraryNotice? {
        val source = refreshSourceOf(playlist) ?: return LibraryNotice.Generic
        val remote =
            when (val fetched = fetch(source)) {
                is Outcome.Err -> return refreshErrorNotice(fetched.error)
                is Outcome.Ok -> fetched.value
            }
        fillCovers?.let { fill ->
            val have = playlist.tracks.filter { it.coverUrl.isNullOrBlank() }.mapTo(HashSet()) { trackIdentity(it) }
            if (have.isNotEmpty()) {
                val covers = HashMap<String, String>()
                for (t in remote.tracks) {
                    val url = t.coverUrl
                    val key = trackIdentity(t)
                    if (!url.isNullOrBlank() && key in have) covers[key] = url
                }
                if (covers.isNotEmpty()) fill(playlist.id, covers)
            }
        }
        val plan = planRefresh(playlist.tracks, remote.tracks)
        if (plan.fresh.isEmpty()) return refreshNotice(plan, null)
        return when (val added = add(playlist.id, plan.fresh)) {
            is Outcome.Err -> refreshErrorNotice(added.error)
            is Outcome.Ok -> refreshNotice(plan, added.value)
        }
    }
}
