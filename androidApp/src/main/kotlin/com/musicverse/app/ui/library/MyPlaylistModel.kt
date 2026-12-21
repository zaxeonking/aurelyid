package com.musicverse.app.ui.library

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.download.BulkEnqueueResult
import com.musicverse.shared.domain.download.EnqueueResult
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.QueuePosition
import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.player.QueueSnapshot
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.MenuQueueContext
import com.musicverse.shared.library.isOfflineBlocked
import com.musicverse.shared.library.isCurrentTrack
import com.musicverse.shared.library.previewQueueAdd
import com.musicverse.shared.library.deletedNotice
import com.musicverse.shared.library.noticeForError
import com.musicverse.shared.library.restoreDeleted
import com.musicverse.shared.library.restoreNotice
import com.musicverse.shared.library.tracksRemovedNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Perakit data detail "Playlist saya" (Fase 22.3; PAR-MYPL-02, 05..08). Aturan murni ada di `shared/library` dan
 * `domain/playlist/UserPlaylistOps.kt`; kelas ini hanya memanggil repositori dan menerjemahkan hasilnya jadi pesan.
 */
class MyPlaylistModel(
    private val scope: CoroutineScope,
    private val mine: UserPlaylistRepository,
    /** Koleksi: hapus playlist hasil "Unduh semua" ikut melepas kartu Spotify-nya (`removeSaved(sourceId)`). */
    private val library: LibraryRepository,
    private val downloads: DownloadRepository,
    private val network: NetworkStatus,
    /** Antrean pemutar saat ini (dipakai untuk memperkirakan hasil "tambah ke antrean" bagi pesan). */
    private val queue: () -> QueueSnapshot,
    private val dispatch: (PlayerEvent) -> Unit,
    /** Masukkan banyak lagu ke pengunduh (`QueueAction.EnqueueAll`); kembalian = hitungan untuk pesan. */
    private val enqueueAll: suspend (List<Track>) -> BulkEnqueueResult,
    /** Masukkan satu lagu ke pengunduh (`QueueAction.Enqueue`), untuk menu lagu "Unduh untuk offline". */
    private val enqueue: suspend (Track) -> EnqueueResult,
    /** "Update podcast": cek episode baru dan taruh di paling atas playlist ini. */
    private val updatePodcast: suspend (String) -> com.musicverse.shared.library.PodcastUpdateOne = {
        com.musicverse.shared.library.PodcastUpdateOne(com.musicverse.shared.library.PodcastUpdateStatus.Failed)
    },
) {
    val playlists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    /** Halaman detail memuat hanya playlist ini (bukan seluruh playlist), plus himpunan lagu disukai untuk tanda hati. */
    fun playlist(id: String): Flow<UserPlaylist?> = mine.playlist(id)

    val likedKeys: Flow<Set<String>> get() = mine.likedIdentities

    /** Kunci unduhan selesai (bahan "redup saat offline"). */
    val downloadedKeys: Flow<Set<String>> get() = downloads.downloads().map { list -> list.mapTo(HashSet()) { it.key } }

    fun isOnline(): Boolean = network.isOnline()

    /** Keadaan antrean saat menu lagu dibuka (aturan `canQueue`, lihat `trackMenuEntries`). */
    fun menuContext(): MenuQueueContext {
        val snapshot = queue()
        return MenuQueueContext(snapshot, snapshot.index?.let { snapshot.queue.getOrNull(it) })
    }

    /** True bila [track] sedang diputar (geser kanan / "Tambah ke antrean" disembunyikan untuknya). */
    fun isCurrent(track: Track): Boolean = isCurrentTrack(queue(), track)

    fun offlineBlocked(
        track: Track,
        downloaded: Set<String>,
    ): Boolean = isOfflineBlocked(network.isOnline(), downloaded, track)

    /**
     * Geser kanan / menu "Tambah ke antrean": hasil dihitung dari antrean yang sama dengan mesin pemutar, lalu aksi
     * dikirim. Lagu dari playlist juga boleh dicampur ke antrean yang sedang berjalan.
     */
    fun addToQueue(
        track: Track,
        position: QueuePosition = QueuePosition.End,
        downloaded: Set<String> = emptySet(),
    ) {
        // Lagu yang sedang diputar tidak pernah ditambahkan lagi (hindari duplikasi di antrean).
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

    /** Tombol "Unduh semua": semua lagu playlist masuk antrean unduhan; pesan menyebut yang dilewati. */
    fun downloadAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        scope.launch { notices.post(LibraryNotice.BulkDownload(enqueueAll(tracks))) }
    }

    /** Menu halaman podcast "Update podcast": episode terbaru selalu ditaruh di paling atas. */
    fun updatePodcast(id: String) {
        scope.launch { notices.post(LibraryNotice.PodcastUpdate(updatePodcast.invoke(id))) }
    }

    /** Menu lagu "Unduh untuk offline". */
    fun downloadTrack(track: Track) {
        scope.launch { notices.post(LibraryNotice.TrackDownload(enqueue(track))) }
    }

    /** Geser kiri: suka / batal suka (Lagu Disukai). */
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

    /** Pesan dari sheet pilih-playlist (22.4): dipasang di bar halaman ini. */
    fun post(notice: LibraryNotice) = notices.post(notice)

    fun undoLast() {
        val action = notices.takeUndo() ?: return
        scope.launch { notices.post(action()) }
    }

    /** Ganti nama; [onDone] true bila berhasil (formulir ditutup), false bila ditolak (pesan tampil, formulir tetap). */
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

    /** Hapus satu playlist + Urungkan; [onDeleted] dipanggil setelah berhasil (halaman kembali ke Pustaka). */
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
                    // Playlist hasil "Unduh semua": kartu Spotify-nya yang tadi disembunyikan ikut dilepas dari Koleksi.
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

    /** Hapus lagu (id lagu di playlist): satu = "Dihapus dari playlist", banyak = jumlah. */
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
