package id.my.aurely.shared.library

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.first

data class SourceSaveResult(
    val playlist: UserPlaylist,
    val added: Int,
    val existed: Boolean,
)

suspend fun saveSourcePlaylist(
    mine: UserPlaylistRepository,
    sourceId: String,
    title: String,
    tracks: List<Track>,
): AppResult<SourceSaveResult> {
    val all = mine.playlists().first()
    val existing =
        all.firstOrNull { it.sourceId == sourceId }
            ?: all.firstOrNull { !isBuiltInPlaylistId(it.id) && playlistNameKey(it.name) == playlistNameKey(title) }
    val target =
        existing
            ?: when (val made = mine.create(title, sourceId)) {
                is Outcome.Ok -> made.value
                is Outcome.Err -> return Outcome.Err(made.error)
            }
    return when (val added = mine.addTracks(target.id, tracks)) {
        is Outcome.Ok -> Outcome.Ok(SourceSaveResult(target, added.value.added, existed = existing != null))
        is Outcome.Err -> Outcome.Err(added.error)
    }
}

fun sourceSaveNotice(
    result: SourceSaveResult,
    auto: Boolean = false,
    album: Boolean = false,
): LibraryNotice = LibraryNotice.PlaylistFromSource(result.playlist.name, result.added, result.existed, auto, album)
