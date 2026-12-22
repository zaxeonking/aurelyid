package id.my.aurely.shared.share

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.UserPlaylistRepository

class ShareCleanupPlaylists(
    private val inner: UserPlaylistRepository,
    private val onDeleted: (List<String>) -> Unit,
) : UserPlaylistRepository by inner {
    override suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>> {
        val result = inner.delete(ids)
        if (result is Outcome.Ok) onDeleted(result.value.map { it.id })
        return result
    }
}
