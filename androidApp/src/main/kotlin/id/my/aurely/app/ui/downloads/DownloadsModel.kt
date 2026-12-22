package id.my.aurely.app.ui.downloads

import id.my.aurely.app.ui.library.NoticeCenter
import id.my.aurely.app.ui.library.PostedNotice
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.QueueAction
import id.my.aurely.shared.library.LibraryNotice
import kotlinx.coroutines.flow.StateFlow
import id.my.aurely.shared.domain.download.run.DownloadQueueController
import id.my.aurely.shared.domain.repository.DownloadRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.downloads.DownloadsScreenState
import id.my.aurely.shared.downloads.RemoveConfirm
import id.my.aurely.shared.downloads.downloadsScreenOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val DOWNLOADS_UI_MIN_INTERVAL_MS = 150L

class DownloadsModel(
    private val scope: CoroutineScope,
    private val downloads: DownloadRepository,
    private val playlists: UserPlaylistRepository,
    private val controller: DownloadQueueController,
    private val erase: suspend (Set<String>) -> Int?,
    podcastIds: Flow<Set<String>> = flowOf(emptySet()),
) {
    val state: Flow<DownloadsScreenState> =
        combine(downloads.downloads(), playlists.playlistsShared, controller.state, podcastIds) { items, lists, queue, pods ->
            DownloadInputs(items, lists, queue, pods)
        }
            .conflate()
            .transform { v ->
                emit(v)
                delay(DOWNLOADS_UI_MIN_INTERVAL_MS)
            }.map { i ->
            downloadsScreenOf(i.items, i.lists, i.queue, i.pods, playlists.episodeIdentities())
        }
            .flowOn(Dispatchers.Default)

    private class DownloadInputs(
        val items: List<Download>,
        val lists: List<id.my.aurely.shared.domain.playlist.UserPlaylist>,
        val queue: id.my.aurely.shared.domain.download.QueueState,
        val pods: Set<String>,
    )

    private val notices = NoticeCenter()

    val notice: StateFlow<PostedNotice?> get() = notices.notice

    fun post(notice: LibraryNotice) = notices.post(notice)

    fun dismissNotice() = notices.dismiss()

    fun pauseAll() = act(QueueAction.Pause)

    fun resumeAll() = act(QueueAction.Resume)

    fun retryAllFailed() = act(QueueAction.RetryAllFailed)

    fun retry(key: String) = act(QueueAction.Retry(key))

    fun cancel(key: String) = act(QueueAction.Cancel(key))

    fun dismissError(key: String) = act(QueueAction.DismissError(key))

    fun hold(key: String) = act(QueueAction.Hold(key))

    fun resumeHeld(key: String) = act(QueueAction.ResumeHeld(key))

    fun downloadNow(key: String) = act(QueueAction.DownloadNow(key))

    fun confirmRemove(
        confirm: RemoveConfirm,
        onDone: (Int?) -> Unit = {},
    ) {
        scope.launch { onDone(erase(confirm.keys)) }
    }

    fun removeOne(
        download: Download,
        onDone: (Int?) -> Unit = {},
    ) {
        scope.launch { onDone(erase(setOf(download.key))) }
    }

    private fun act(action: QueueAction) {
        scope.launch { controller.dispatch(action) }
    }
}
