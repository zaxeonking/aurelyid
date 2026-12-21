package com.musicverse.app.ui.history

import com.musicverse.app.ui.library.NoticeCenter
import com.musicverse.app.ui.library.PostedNotice
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.noticeForError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Perakit data halaman Riwayat (`/history`; PAR-HIS-01..03): log pemutaran lengkap (terbaru di atas), hapus satu
 * entri, dan hapus seluruh riwayat TANPA konfirmasi dan TANPA Urungkan (keputusan D3). Pengelompokan dan statistik =
 * fungsi murni di `shared/history`.
 */
class HistoryModel(
    private val scope: CoroutineScope,
    private val playLog: PlayLogRepository,
) {
    val entries: Flow<List<PlayLogEntry>> get() = playLog.entries()

    private val notices = NoticeCenter()
    val notice: StateFlow<PostedNotice?> get() = notices.notice

    fun dismissNotice() = notices.dismiss()

    /** Pesan dari sheet (simpan ke playlist, radio) yang tampil di bar halaman ini. */
    fun notify(notice: LibraryNotice) = notices.post(notice)

    /** "Hapus dari riwayat": satu pemutaran; galat jadi pesan. */
    fun remove(entry: PlayLogEntry) {
        scope.launch {
            when (val r = playLog.remove(entry)) {
                is Outcome.Err -> notices.post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }

    /** "Hapus seluruh riwayat": langsung, tanpa konfirmasi/Urungkan (D3). */
    fun clearAll() {
        scope.launch {
            when (val r = playLog.clear()) {
                is Outcome.Err -> notices.post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }
}
