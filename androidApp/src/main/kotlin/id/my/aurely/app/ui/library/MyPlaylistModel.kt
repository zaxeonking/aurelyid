package id.my.aurely.app.ui.library

import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.download.BulkEnqueueResult
import id.my.aurely.shared.domain.download.EnqueueResult
import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.QueuePosition
import id.my.aurely.shared.domain.player.QueueAddResult
import id.my.aurely.shared.domain.player.QueueSnapshot
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.DownloadRepository
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.MenuQueueContext
import id.my.aurely.shared.library.isOfflineBlocked
import id.my.aurely.shared.library.isCurrentTrack
import id.my.aurely.shared.library.previewQueueAdd
import id.my.aurely.shared.library.deletedNotice
import id.my.aurely.shared.library.noticeForError
import id.my.aurely.shared.library.restoreDeleted
import id.my.aurely.shared.library.restoreNotice
import id.my.aurely.shared.library.tracksRemovedNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MyPlaylistModel(
    private val scope: CoroutineScope,
    private val mine: UserPlaylistRepository,
    private val library: LibraryRepository,
    private val downloads: DownloadRepository,
    private val network: NetworkStatus,
    private val queue: () -> QueueSnapshot,
    private val dispatch: (PlayerEvent) -> Unit,
    private val enqueueAll: suspend (List<Track>) -> BulkEnqueueResult,
    private val enqueue: suspend (Track) -> EnqueueResult,
    private val updatePodcast: suspend (String) -> id.my.aurely.shared.library.PodcastUpdateOne = {
        id.my.aurely.shared.library.PodcastUpdateOne(id.my.aurely.shared.library.PodcastUpdateStatus.Failed)
    },
) {
    val playlists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    fun playlist(id: String): Flow<UserPlaylist?> = mine.playlist(id)

    val likedKeys: Flow<Set<String>> get() = mine.likedIdentities

    val downloadedKeys: Flow<Set<String>> get() = downloads.downloads().map { list -> list.mapTo(HashSet()) { it.key } }

    fun isOnline(): Boolean = network.isOnline()

    fun menuContext(): MenuQueueContext {
        val snapshot = queue()
        return MenuQueueContext(snapshot, snapshot.index?.let { snapshot.queue.getOrNull(it) })
    }

    fun isCurrent(track: Track): Boolean = isCurrentTrack(queue(), track)

    fun offlineBlocked(
        track: Track,
        downloaded: Set<String>,
    ): Boolean = isOfflineBlocked(network.isOnline(), downloaded, track)

    fun addToQueue(
        track: Track,
        position: QueuePosition = QueuePosition.End,
        downloaded: Set<String> = emptySet(),
    ) {
        if (isCurrentTrack(queue(), track)) {
            notices.post(LibraryNotice.QueueResult(QueueAddResult.Current))
            return
        }
        if (offlineBlocked(track, downloaded)) {
            notices.post(LibraryNotice.OfflineBlocked)
            return
        }
        val result = previewQueueAdd(queue(), track, position, fromSearch = true)
        dispatch(UserAction.AddToQueue(track, position, fromSearch = true))
        notices.post(LibraryNotice.QueueResult(result))
    }

    fun downloadAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        scope.launch { notices.post(LibraryNotice.BulkDownload(enqueueAll(tracks))) }
    }

    fun updatePodcast(id: String) {
        scope.launch { notices.post(LibraryNotice.PodcastUpdate(updatePodcast.invoke(id))) }
    }

    fun downloadTrack(track: Track) {
        scope.launch { notices.post(LibraryNotice.TrackDownload(enqueue(track))) }
    }

    fun toggleLike(track: Track) {
        scope.launch {
            val podcast = mine.isPodcastLike(track)
            when (val r = mine.toggleLike(track)) {
                is Outcome.Ok -> notices.post(LibraryNotice.LikeChanged(r.value, podcast))
                is Outcome.Err -> notices.post(noticeForError(r.error))
            }
        }
    }

    private val notices = NoticeCenter()
    val notice: StateFlow<PostedNotice?> get() = notices.notice

    fun dismissNotice() = notices.dismiss()

    fun post(notice: LibraryNotice) = notices.post(notice)

    fun undoLast() {
        val action = notices.takeUndo() ?: return
        scope.launch { notices.post(action()) }
    }

    fun rename(
        id: String,
        name: String,
        onDone: (Boolean) -> Unit,
    ) {
        scope.launch {
            when (val r = mine.rename(id, name)) {
                is Outcome.Ok -> onDone(true)
                is Outcome.Err -> {
                    notices.post(noticeForError(r.error))
                    onDone(false)
                }
            }
        }
    }

    fun setPinned(
        id: String,
        pinned: Boolean,
    ) {
        scope.launch {
            when (val r = mine.setPinned(id, pinned)) {
                is Outcome.Ok -> notices.post(LibraryNotice.PinChanged(pinned))
                is Outcome.Err -> notices.post(noticeForError(r.error))
            }
        }
    }

    fun delete(
        id: String,
        onDeleted: () -> Unit,
    ) {
        scope.launch {
            when (val r = mine.delete(listOf(id))) {
                is Outcome.Err -> notices.post(noticeForError(r.error))
                is Outcome.Ok -> {
                    val deleted = r.value
                    val names = deleted.map { it.name }
                    val sourceIds = deleted.mapNotNull { it.sourceId }
                    if (sourceIds.isNotEmpty()) library.remove(sourceIds)
                    notices.post(deletedNotice(names)) {
                        restoreNotice(names, restoreDeleted(deleted) { mine.restore(it) })
                    }
                    onDeleted()
                }
            }
        }
    }

    fun removeTracks(
        id: String,
        trackIds: List<String>,
        onDone: () -> Unit = {},
    ) {
        scope.launch {
            when (val r = mine.removeTracks(id, trackIds)) {
                is Outcome.Ok -> {
                    notices.post(tracksRemovedNotice(r.value))
                    onDone()
                }
                is Outcome.Err -> notices.post(noticeForError(r.error))
            }
        }
    }

    fun move(
        id: String,
        from: Int,
        to: Int,
    ) {
        scope.launch {
            val r = mine.moveTrack(id, from, to)
            if (r is Outcome.Err) notices.post(noticeForError(r.error))
        }
    }
}
