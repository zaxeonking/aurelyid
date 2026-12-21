package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.domain.download.BulkEnqueueResult
import com.musicverse.shared.domain.download.EnqueueResult
import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.TransferResult

/**
 * Pesan singkat (toast) Pustaka/Playlist. Hanya KODE + data; teks Indonesia ada di `strings.xml` (keputusan D2, `05` §5).
 * Teks legacy yang dibakukan (PAR-LIB-04, PAR-MYPL-*) dicatat pada tiap kasus supaya pemetaan string bisa diperiksa.
 */
sealed interface LibraryNotice {
    /** `"<judul>" dihapus dari Koleksi` */
    data class RemovedFromCollection(
        val title: String,
    ) : LibraryNotice

    /** `N playlist dihapus` + Urungkan (hapus banyak di Koleksi atau Playlist saya). */
    data class PlaylistsDeleted(
        val count: Int,
    ) : LibraryNotice

    /** `Playlist "<nama>" dihapus` + Urungkan. */
    data class PlaylistDeleted(
        val name: String,
    ) : LibraryNotice

    /** `N playlist dikembalikan` */
    data class PlaylistsRestored(
        val count: Int,
    ) : LibraryNotice

    /** `Playlist "<nama>" dikembalikan` */
    data class PlaylistRestored(
        val name: String,
    ) : LibraryNotice

    /** `Sebagian playlist tidak bisa dikembalikan` */
    data object RestoreIncomplete : LibraryNotice

    /** `Nama playlist diganti jadi "X"` (menu kartu playlist di Pustaka). */
    data class Renamed(
        val name: String,
    ) : LibraryNotice

    /** "Playlist disematkan di atas" / "Sematan dilepas" */
    data class PinChanged(
        val pinned: Boolean,
    ) : LibraryNotice

    /** Playlist [name] dipindah ke halaman Podcasts ([toPodcasts] = true) atau dikembalikan ke daftar Playlist. */
    data class PodcastMoved(
        val name: String,
        val toPodcasts: Boolean,
    ) : LibraryNotice

    /** "Dihapus dari playlist" (satu lagu) atau `N lagu dihapus dari playlist`. */
    data class TracksRemoved(
        val count: Int,
    ) : LibraryNotice

    /** Salin/pindah selesai ke playlist [toName]. Teks legacy belum dibaca **[?]** (D22-6); UI menyusun dari angka. */
    data class Transferred(
        val mode: TransferMode,
        val result: TransferResult,
        val toName: String,
        /** Asal/tujuannya podcast: teks memakai kata podcast/episode. */
        val podcast: Boolean = false,
    ) : LibraryNotice

    /** Hasil tombol "Update podcast" di halaman satu podcast. */
    data class PodcastUpdate(
        val result: PodcastUpdateOne,
    ) : LibraryNotice

    /** Satu lagu ditambahkan ke playlist [name] (22.4, teks **[?]**). */
    data class AddedToPlaylist(
        val name: String,
    ) : LibraryNotice

    /** Beberapa lagu ditambahkan ke playlist [name]; `result.skipped` = sudah ada atau melewati batas (22.4, **[?]**). */
    data class TracksAdded(
        val name: String,
        val result: BulkAddResult,
    ) : LibraryNotice

    /** Playlist [name] dibuat tanpa lagu (22.4, **[?]**). */
    data class PlaylistCreated(
        val name: String,
    ) : LibraryNotice

    /** Segarkan dari Spotify: tidak ada lagu baru. `Sudah yang terbaru (N lagu di Spotify).` (PAR-MYPL-09) */
    data class RefreshUpToDate(
        val total: Int,
    ) : LibraryNotice

    /** Segarkan dari Spotify: `N lagu baru ditambahkan dari Spotify.` (PAR-MYPL-09) */
    data class RefreshAdded(
        val added: Int,
    ) : LibraryNotice

    /** Pilihan manual tersimpan: `Disimpan: “<judul hasil>” dipakai untuk lagu ini` (legacy `ManualSearchSheet`). */
    data class ManualPinned(
        val title: String,
    ) : LibraryNotice

    /** `Pilihan tidak bisa disimpan (penyimpanan penuh atau tidak bisa diakses).` */
    data object ManualPinFailed : LibraryNotice

    /** Hasil "Unduh semua" (legacy `bulkDownloadText`): jumlah antre, sudah ada, sedang berjalan, atau tak didukung. */
    data class BulkDownload(
        val result: BulkEnqueueResult,
    ) : LibraryNotice

    /** Hasil "Unduh untuk offline" satu lagu dari menu lagu (teks legacy belum dibaca **[?]**). */
    data class TrackDownload(
        val result: EnqueueResult,
    ) : LibraryNotice

    /** "Unduh yang baru": [added] lagu baru dari Spotify (0 = sudah terbaru) lalu hasil mengantre unduhan. */
    data class SyncDownload(
        val added: Int,
        val result: BulkEnqueueResult,
    ) : LibraryNotice

    /** Toast setelah penanda waktu podcast ditambahkan dari menu pemutar. */
    data object BookmarkAdded : LibraryNotice

    /** Toast saat radio dimulai dari menu lagu. */
    data object RadioStarted : LibraryNotice

    /** Radio mulai-manual tidak menemukan lagu yang mirip (toast `onNothingFound`). */
    data object RadioNothingFound : LibraryNotice

    /** Pilihan manual dilepas (menu lagu). */
    data class ManualPinCleared(
        val title: String,
    ) : LibraryNotice

    /**
     * Playlist Spotify dijadikan playlist di Playlist saya (PAR-SRCH-07/08). Teks legacy: pertama kali
     * `Playlist “<nama>” ditambahkan (N lagu)`; lagi dengan lagu baru `N lagu baru ditambahkan ke “<nama>”`; tanpa lagu
     * baru `“<nama>” sudah punya semua lagu ini`; tambah otomatis `Playlist “<nama>” ditambahkan (N lagu baru)`.
     */
    data class PlaylistFromSource(
        val name: String,
        val added: Int,
        val existed: Boolean,
        val auto: Boolean,
        /** True = disimpan sebagai Album: pesan pertama kali berbunyi "Album ...", bukan "Playlist ...". */
        val album: Boolean = false,
    ) : LibraryNotice

    /** Hasil menambah lagu ke antrean lewat geser/menu (legacy `QUEUE_RESULT_TEXT`). */
    data class QueueResult(
        val result: QueueAddResult,
    ) : LibraryNotice

    /** `Ditambahkan ke Lagu Disukai` / `Dihapus dari Lagu Disukai` (geser kiri). */
    data class LikeChanged(
        val liked: Boolean,
        /** true = episode podcast, masuk/keluar "Liked Podcasts" (bukan "Liked Songs"). */
        val podcast: Boolean = false,
    ) : LibraryNotice

    /** Offline dan belum diunduh (legacy `OFFLINE_BLOCK_TEXT`). */
    data object OfflineBlocked : LibraryNotice

    /** Galat penyimpanan: teks per [StorageError] ada di [storageErrorKey]. */
    data class Failure(
        val reason: StorageError,
    ) : LibraryNotice

    /** Galat jaringan saat segarkan: "Server sedang bermasalah. Coba lagi." (PAR-MYPL-09). */
    data object ServerProblem : LibraryNotice

    /** Galat lain tanpa teks khusus. */
    data object Generic : LibraryNotice

    /** Notifikasi bisa diurungkan (tombol "Urungkan"). */
    val undoable: Boolean get() = this is PlaylistsDeleted || this is PlaylistDeleted
}

/**
 * Kunci teks galat penyimpanan (padanan `myPlaylistErrorText`): `invalid` → "Nama atau data tidak valid";
 * `limit` → "Batas playlist atau jumlah lagu sudah tercapai"; `duplicate` → "Lagu ini sudah ada di playlist itu";
 * `protected` → "Playlist bawaan tidak bisa dihapus atau diganti namanya"; `missing` → "Playlist tidak ditemukan" (D22-4:
 * teks `missing` diturunkan dari PAR-MYPL-11, bukan dari `myPlaylistErrorText` yang belum dibaca).
 */
fun storageErrorKey(error: StorageError): String =
    when (error) {
        StorageError.Invalid -> "invalid"
        StorageError.Limit -> "limit"
        StorageError.Duplicate -> "duplicate"
        StorageError.DuplicateName -> "duplicateName"
        StorageError.Protected -> "protected"
        StorageError.Missing -> "missing"
    }

/** Galat repositori → pesan. Jaringan = "server bermasalah"; sisanya tanpa teks khusus. */
fun noticeForError(error: MvError): LibraryNotice =
    when (error) {
        is MvError.Storage -> LibraryNotice.Failure(error.error)
        is MvError.Network, is MvError.BadResponse -> LibraryNotice.ServerProblem
        else -> LibraryNotice.Generic
    }

/** Pesan setelah hapus: satu playlist menyebut nama, banyak menyebut jumlah. */
fun deletedNotice(names: List<String>): LibraryNotice =
    if (names.size == 1) LibraryNotice.PlaylistDeleted(names[0]) else LibraryNotice.PlaylistsDeleted(names.size)

fun tracksRemovedNotice(count: Int): LibraryNotice = LibraryNotice.TracksRemoved(count)
