package id.my.aurely.app.ui.history

import id.my.aurely.app.ui.library.NoticeCenter
import id.my.aurely.app.ui.library.PostedNotice
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.noticeForError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class HistoryModel(
    private val scope: CoroutineScope,
    private val playLog: PlayLogRepository,
) {
    val entries: Flow<List<PlayLogEntry>> get() = playLog.entries()

    private val notices = NoticeCenter()
    val notice: StateFlow<PostedNotice?> get() = notices.notice

    fun dismissNotice() = notices.dismiss()

    fun notify(notice: LibraryNotice) = notices.post(notice)

    fun remove(entry: PlayLogEntry) {
        scope.launch {
            when (val r = playLog.remove(entry)) {
                is Outcome.Err -> notices.post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }

    fun clearAll() {
        scope.launch {
            when (val r = playLog.clear()) {
                is Outcome.Err -> notices.post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }
}
