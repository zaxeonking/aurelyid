package id.my.aurely.app.ui.library

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.noticeForError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PickerOutcome(
    val notice: LibraryNotice,
    val ok: Boolean,
)

class PlaylistPickerModel(
    private val scope: CoroutineScope,
    private val mine: UserPlaylistRepository,
    private val readPodcastIds: suspend () -> Set<String> = { emptySet() },
    private val markPodcast: suspend (String) -> Unit = {},
    private val followPodcast: suspend (String, id.my.aurely.shared.search.PodcastShow, List<Track>) -> Unit = { _, _, _ -> },
) {
    val playlists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    val withPodcastIds: Flow<Pair<List<UserPlaylist>, Set<String>>> get() = mine.playlistsShared.map { it to readPodcastIds() }

    fun createPodcastAndAdd(
        name: String,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
    ) {
        scope.launch {
            when (val created = mine.create(name)) {
                is Outcome.Err -> done(PickerOutcome(noticeForError(created.error), false))
                is Outcome.Ok -> {
                    markPodcast(created.value.id)
                    done(addNow(created.value.id, created.value.name, tracks))
                }
            }
        }
    }

    fun add(
        target: UserPlaylist,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
    ) {
        if (tracks.isEmpty()) return
        scope.launch { done(addNow(target.id, target.name, tracks)) }
    }

    fun createAndAdd(
        name: String,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
    ) {
        scope.launch {
            when (val created = mine.create(name)) {
                is Outcome.Err -> done(PickerOutcome(noticeForError(created.error), false))
                is Outcome.Ok -> {
                    val playlist = created.value
                    if (tracks.isEmpty()) {
                        done(PickerOutcome(LibraryNotice.PlaylistCreated(playlist.name), true))
                    } else {
                        done(addNow(playlist.id, playlist.name, tracks))
                    }
                }
            }
        }
    }

    fun saveAsPodcast(
        name: String,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
        show: id.my.aurely.shared.search.PodcastShow? = null,
    ) {
        if (tracks.isEmpty()) return
        scope.launch {
            val existing = mine.playlists().first().firstOrNull { it.sourceId == null && it.name == name && !id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId(it.id) }
            val target =
                existing
                    ?: when (val created = mine.create(name)) {
                        is Outcome.Ok -> created.value
                        is Outcome.Err -> return@launch done(PickerOutcome(noticeForError(created.error), false))
                    }
            markPodcast(target.id)
            if (show != null) followPodcast(target.id, show, tracks)
            done(addNow(target.id, target.name, tracks))
        }
    }

    fun transfer(
        fromId: String,
        to: UserPlaylist,
        trackIds: Set<String>?,
        mode: TransferMode,
        podcast: Boolean = false,
        done: (PickerOutcome) -> Unit,
    ) {
        scope.launch {
            val r = mine.transfer(fromId, to.id, trackIds?.toList(), mode)
            done(
                when (r) {
                    is Outcome.Ok -> PickerOutcome(LibraryNotice.Transferred(mode, r.value, to.name, podcast), true)
                    is Outcome.Err -> PickerOutcome(noticeForError(r.error), false)
                },
            )
        }
    }

    private suspend fun addNow(
        id: String,
        name: String,
        tracks: List<Track>,
    ): PickerOutcome =
        if (tracks.size == 1) {
            when (val r = mine.addTrack(id, tracks[0])) {
                is Outcome.Ok -> PickerOutcome(LibraryNotice.AddedToPlaylist(name), true)
                is Outcome.Err -> PickerOutcome(noticeForError(r.error), false)
            }
        } else {
            when (val r = mine.addTracks(id, tracks)) {
                is Outcome.Ok -> PickerOutcome(LibraryNotice.TracksAdded(name, r.value), true)
                is Outcome.Err -> PickerOutcome(noticeForError(r.error), false)
            }
        }
}
