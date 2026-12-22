package id.my.aurely.app.ui.library

import id.my.aurely.shared.library.LibraryNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class PostedNotice(
    val notice: LibraryNotice,
    val seq: Long,
)

class NoticeCenter {
    private val state = MutableStateFlow<PostedNotice?>(null)
    val notice: StateFlow<PostedNotice?> = state

    private var seq = 0L
    private var undo: (suspend () -> LibraryNotice)? = null

    fun post(
        notice: LibraryNotice,
        undoAction: (suspend () -> LibraryNotice)? = null,
    ) {
        undo = undoAction
        state.value = PostedNotice(notice, ++seq)
    }

    fun dismiss() {
        state.value = null
        undo = null
    }

    fun takeUndo(): (suspend () -> LibraryNotice)? = undo.also { undo = null }
}
