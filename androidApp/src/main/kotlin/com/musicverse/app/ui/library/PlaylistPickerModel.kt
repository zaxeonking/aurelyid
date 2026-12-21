package com.musicverse.app.ui.library

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.noticeForError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Hasil satu aksi sheet: [ok] true = sheet ditutup dan [notice] diteruskan ke halaman; false = sheet tetap, [notice] tampil di dalam sheet. */
class PickerOutcome(
    val notice: LibraryNotice,
    val ok: Boolean,
)

/**
 * Perakit aksi sheet pilih-playlist (Fase 22.4; PAR-MYPL-01, PAR-MYPL-12): tambah lagu, buat playlist baru (+ lagu),
 * salin/pindah. Tidak punya pesan sendiri: hasilnya dikembalikan lewat callback supaya halaman pemanggil (Pustaka,
 * detail playlist, nanti Cari dan Unduhan) memasangnya di `NoticeCenter`-nya. Aturan ada di
 * `domain/playlist/UserPlaylistOps.kt`; repositori menjalankannya dalam satu transaksi.
 * Callback dipanggil di dispatcher [scope] (utama).
 */
class PlaylistPickerModel(
    private val scope: CoroutineScope,
    private val mine: UserPlaylistRepository,
    /** Id playlist buatan yang ditandai podcast (dibaca langsung dari penyimpanan, jadi selalu terbaru). */
    private val readPodcastIds: suspend () -> Set<String> = { emptySet() },
    /** Tandai playlist baru sebagai podcast (supaya tampil di halaman Podcasts). */
    private val markPodcast: suspend (String) -> Unit = {},
    /** Ikuti acara untuk playlist ini: episode baru ditaruh di paling atas secara otomatis. */
    private val followPodcast: suspend (String, com.musicverse.shared.search.PodcastShow, List<Track>) -> Unit = { _, _, _ -> },
) {
    val playlists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    /** Semua playlist buatan + id yang ditandai podcast; dipakai sheet untuk menawarkan "Tambah ke podcast" pada episode. */
    val withPodcastIds: Flow<Pair<List<UserPlaylist>, Set<String>>> get() = mine.playlistsShared.map { it to readPodcastIds() }

    /** Buat podcast baru [name] (playlist buatan yang ditandai podcast), lalu isi dengan [tracks]. */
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

    /** Tambah [tracks] ke [target]. Satu lagu = `addTrack` (sudah ada menolak, `Duplicate`); banyak = `addTracks` (yang sudah ada dilewati). */
    fun add(
        target: UserPlaylist,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
    ) {
        if (tracks.isEmpty()) return
        scope.launch { done(addNow(target.id, target.name, tracks)) }
    }

    /**
     * Buat playlist [name], lalu isi dengan [tracks] bila ada. Nama ditolak = sheet tetap dengan pesan. Bila pembuatan
     * berhasil tetapi pengisian gagal, playlist tetap ada (muncul di daftar sheet) dan pesan galat pengisian tampil.
     */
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

    /**
     * "Simpan ke Podcast" langsung: satu acara = satu podcast bernama [name] (dikenali lewat nama, tanpa `sourceId`).
     * Dibuat + ditandai podcast bila belum ada; menekan lagi hanya menambah episode baru (yang sudah ada dilewati).
     */
    fun saveAsPodcast(
        name: String,
        tracks: List<Track>,
        done: (PickerOutcome) -> Unit,
        show: com.musicverse.shared.search.PodcastShow? = null,
    ) {
        if (tracks.isEmpty()) return
        scope.launch {
            val existing = mine.playlists().first().firstOrNull { it.sourceId == null && it.name == name && !com.musicverse.shared.domain.playlist.isBuiltInPlaylistId(it.id) }
            val target =
                existing
                    ?: when (val created = mine.create(name)) {
                        is Outcome.Ok -> created.value
                        is Outcome.Err -> return@launch done(PickerOutcome(noticeForError(created.error), false))
                    }
            markPodcast(target.id)
            // Acara dikenal = ikuti: episode baru berikutnya masuk otomatis di paling atas.
            if (show != null) followPodcast(target.id, show, tracks)
            done(addNow(target.id, target.name, tracks))
        }
    }

    /** Salin/pindah dari [fromId] ke [to]; [trackIds] null = seluruh playlist asal. */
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
