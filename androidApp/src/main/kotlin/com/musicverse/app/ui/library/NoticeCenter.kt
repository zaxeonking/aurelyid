package com.musicverse.app.ui.library

import com.musicverse.shared.library.LibraryNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Pesan yang sedang tampil; [seq] berubah tiap pesan baru supaya pesan sama berurutan tetap memicu tampilan ulang. */
data class PostedNotice(
    val notice: LibraryNotice,
    val seq: Long,
)

/** Satu pesan aktif + aksi Urungkan-nya; dipakai bersama `LibraryModel` dan `MyPlaylistModel` (hanya thread utama). */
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

    /** Ambil aksi Urungkan (sekali pakai); null bila tidak ada. */
    fun takeUndo(): (suspend () -> LibraryNotice)? = undo.also { undo = null }
}
