package com.musicverse.app.ui.downloads

import com.musicverse.app.ui.library.NoticeCenter
import com.musicverse.app.ui.library.PostedNotice
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.QueueAction
import com.musicverse.shared.library.LibraryNotice
import kotlinx.coroutines.flow.StateFlow
import com.musicverse.shared.domain.download.run.DownloadQueueController
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.downloads.DownloadsScreenState
import com.musicverse.shared.downloads.RemoveConfirm
import com.musicverse.shared.downloads.downloadsScreenOf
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

/**
 * Penghubung layar Unduhan (Fase 24.2; legacy `DownloadsSection.tsx`). Menggabungkan indeks unduhan, playlist, dan
 * antrean menjadi satu [DownloadsScreenState] (aturan murni: `shared/downloads/DownloadsScreenState.kt`) dan meneruskan
 * aksi tombol ke [DownloadQueueController]. Tidak ada keputusan tampilan di sini.
 */
private const val DOWNLOADS_UI_MIN_INTERVAL_MS = 150L

class DownloadsModel(
    private val scope: CoroutineScope,
    private val downloads: DownloadRepository,
    private val playlists: UserPlaylistRepository,
    private val controller: DownloadQueueController,
    /** Menghapus unduhan + berkasnya; jumlah terhapus, null bila ditolak (`DownloadEraser.erase`). */
    private val erase: suspend (Set<String>) -> Int?,
    /** Id playlist buatan yang ditandai podcast (`LibraryModel.podcastIds`): menentukan bagian Playlist atau Podcast. */
    podcastIds: Flow<Set<String>> = flowOf(emptySet()),
) {
    val state: Flow<DownloadsScreenState> =
        combine(downloads.downloads(), playlists.playlistsShared, controller.state, podcastIds) { items, lists, queue, pods ->
            DownloadInputs(items, lists, queue, pods)
        }
            // Kemajuan unduhan mengubah antrean berkali-kali per detik; tiap perubahan menghitung ulang seluruh layar
            // (`downloadsScreenOf`) dan menyusun ulang daftar. Ambil yang terbaru, maksimal ~7x per detik (nilai pertama langsung).
            .conflate()
            .transform { v ->
                emit(v)
                delay(DOWNLOADS_UI_MIN_INTERVAL_MS)
            }.map { i ->
            // Episode terunduh punya id kunci (bukan `ytpod:`): dikenali lewat identitasnya supaya masuk bagian Podcast.
            downloadsScreenOf(i.items, i.lists, i.queue, i.pods, playlists.episodeIdentities())
        }
            // Pengelompokan unduhan memindai semua lagu semua playlist; jalan di thread latar, bukan thread utama.
            .flowOn(Dispatchers.Default)

    private class DownloadInputs(
        val items: List<Download>,
        val lists: List<com.musicverse.shared.domain.playlist.UserPlaylist>,
        val queue: com.musicverse.shared.domain.download.QueueState,
        val pods: Set<String>,
    )

    private val notices = NoticeCenter()

    /** Pesan dari sheet pindah/cari manual (bar di bawah layar, sama dengan Pustaka). */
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

    /** Konfirmasi hapus kelompok disetujui. [onDone] menerima jumlah terhapus (null = gagal). */
    fun confirmRemove(
        confirm: RemoveConfirm,
        onDone: (Int?) -> Unit = {},
    ) {
        scope.launch { onDone(erase(confirm.keys)) }
    }

    /** Tombol hapus di satu baris (legacy `removeDownload(key)`, tanpa konfirmasi). */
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
