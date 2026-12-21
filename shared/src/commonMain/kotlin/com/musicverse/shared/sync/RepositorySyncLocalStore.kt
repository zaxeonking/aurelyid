package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.playlistNameKey
import kotlinx.coroutines.flow.first

/** Adapter [SyncLocalStore] di atas [UserPlaylistRepository] yang sudah ada. */
class RepositorySyncLocalStore(
    private val repository: UserPlaylistRepository,
) : SyncLocalStore {
    override suspend fun playlist(localId: String): UserPlaylist? = repository.playlists().first().firstOrNull { it.id == localId }

    /** Nama sudah dipakai playlist lain = pakai playlist itu (digabung), tidak membuat playlist kembar. */
    override suspend fun createPlaylist(name: String): AppResult<String> =
        when (val made = repository.create(name)) {
            is Outcome.Ok -> Outcome.Ok(made.value.id)
            is Outcome.Err -> {
                val key = playlistNameKey(name)
                val same =
                    if (made.error == MvError.Storage(StorageError.DuplicateName)) {
                        repository.playlists().first().firstOrNull { !isBuiltInPlaylistId(it.id) && playlistNameKey(it.name) == key }
                    } else {
                        null
                    }
                if (same != null) Outcome.Ok(same.id) else Outcome.Err(made.error)
            }
        }

    override suspend fun addTracks(
        localId: String,
        tracks: List<Track>,
    ): AppResult<Unit> = repository.addTracks(localId, tracks).map { }

    override suspend fun addTracksCounted(
        localId: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> = repository.addTracks(localId, tracks)

    override suspend fun removeTracks(
        localId: String,
        trackIds: List<String>,
    ): AppResult<Int> = repository.removeTracks(localId, trackIds)
}
