package com.musicverse.app.ui.library

import com.musicverse.shared.domain.download.BulkEnqueueResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.Availability
import com.musicverse.shared.library.AvailabilityChecker
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.ManualPinner
import com.musicverse.shared.library.ManualSearchResult
import com.musicverse.shared.library.ManualSearcher
import com.musicverse.shared.library.PlaylistRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Alat playlist Fase 22.5: segarkan dari Spotify (PAR-MYPL-09), cek ketersediaan (PAR-LIB-07), dan cari manual
 * (PAR-LIB-08). Logika ada di `shared/library`; kelas ini hanya memegang status layar dan menjalankannya di scope
 * aplikasi (thread utama). Pesan hasil dikirim lewat callback `post` milik halaman pemanggil.
 */
class PlaylistToolsModel(
    private val scope: CoroutineScope,
    private val refresher: PlaylistRefresher,
    private val checker: AvailabilityChecker,
    private val searcher: ManualSearcher,
    private val pinner: ManualPinner,
    /** Membuang hasil resolve lagu (legacy `forgetResolved`), supaya pilihan yang dilepas tidak tersisa di cache. */
    private val forgetResolved: suspend (Track) -> Unit = {},
    /** "Unduh yang baru": mengantre lagu playlist ke pengunduh (`QueueAction.EnqueueAll`; yang sudah ada dilewati mesin). */
    private val enqueueAll: suspend (List<Track>) -> BulkEnqueueResult = { BulkEnqueueResult(unsupported = true) },
    /** Lagu playlist TERBARU (setelah segarkan menambah lagu), dibaca dari repositori. */
    private val loadTracks: suspend (playlistId: String) -> List<Track> = { emptyList() },
) {
    private val refreshingState = MutableStateFlow<Set<String>>(emptySet())

    /** ID playlist yang sedang disegarkan (tombol dinonaktifkan selama itu). */
    val refreshing: StateFlow<Set<String>> = refreshingState

    private val availabilityState = MutableStateFlow<Map<String, Availability>>(emptyMap())

    /** Keadaan per ID lagu di playlist; kosong = panel tidak tampil. */
    val availability: StateFlow<Map<String, Availability>> = availabilityState

    private val checkingState = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = checkingState

    private var checkJob: Job? = null
    private var checkRun = 0L

    /** Kunci (playlist + jumlah lagu) cek yang sedang/sudah berjalan; dipakai agar kembali ke layar tidak mengulang cek. */
    private var activeCheckKey: String? = null

    /** Mulai cek untuk [key] hanya bila belum berjalan / belum ada hasil untuk kunci yang sama. */
    fun ensureAvailabilityCheck(
        key: String,
        tracks: List<Track>,
    ) {
        if (key == activeCheckKey && (checkingState.value || availabilityState.value.isNotEmpty())) return
        activeCheckKey = key
        checkAvailability(tracks)
    }

    fun refresh(
        playlist: UserPlaylist,
        post: (LibraryNotice) -> Unit,
    ) {
        if (playlist.id in refreshingState.value) return
        refreshingState.update { it + playlist.id }
        scope.launch {
            try {
                refresher.refresh(playlist)?.let(post)
            } finally {
                refreshingState.update { it - playlist.id }
            }
        }
    }

    /**
     * "Unduh yang baru" (legacy `RefreshChoiceSheet`, aksi kedua): segarkan dari Spotify seperti [refresh], lalu
     * antre unduhan seluruh lagu playlist yang belum terunduh. Galat segarkan menghentikan langkah unduh dan
     * pesan galatnya yang tampil. Tombol segarkan ikut nonaktif selama proses (status [refreshing] yang sama).
     */
    fun syncAndDownload(
        playlist: UserPlaylist,
        post: (LibraryNotice) -> Unit,
    ) {
        if (playlist.id in refreshingState.value) return
        refreshingState.update { it + playlist.id }
        scope.launch {
            try {
                val notice = refresher.refresh(playlist)
                val added =
                    when (notice) {
                        is LibraryNotice.RefreshAdded -> notice.added
                        is LibraryNotice.RefreshUpToDate -> 0
                        // Galat (atau null = dibatalkan): tampilkan pesannya, jangan lanjut mengunduh.
                        else -> {
                            notice?.let(post)
                            return@launch
                        }
                    }
                val tracks = loadTracks(playlist.id)
                if (tracks.isEmpty()) {
                    notice?.let(post)
                    return@launch
                }
                post(LibraryNotice.SyncDownload(added, enqueueAll(tracks)))
            } finally {
                refreshingState.update { it - playlist.id }
            }
        }
    }

    /** Mulai (atau ulangi) cek ketersediaan untuk [tracks]; pemeriksaan yang sedang berjalan dibatalkan. */
    fun checkAvailability(tracks: List<Track>) {
        checkJob?.cancel()
        if (tracks.isEmpty()) {
            checkingState.value = false
            availabilityState.value = emptyMap()
            return
        }
        availabilityState.value = tracks.associate { it.id.value to Availability.Unknown }
        checkingState.value = true
        val run = ++checkRun
        checkJob =
            scope.launch {
                try {
                    checker.check(tracks) { id, state -> availabilityState.update { it + (id to state) } }
                } finally {
                    if (run == checkRun) checkingState.value = false
                }
            }
    }

    /** Hentikan pemeriksaan; lagu yang belum selesai kembali "belum diperiksa". Hasil yang sudah ada dipertahankan. */
    fun stopCheck() {
        checkJob?.cancel()
        checkJob = null
        checkRun++
        checkingState.value = false
        availabilityState.update { map -> map.mapValues { if (it.value == Availability.Checking) Availability.Unknown else it.value } }
    }

    /** Tutup panel: hentikan dan lupakan hasil. */
    fun clearAvailability() {
        activeCheckKey = null
        stopCheck()
        availabilityState.value = emptyMap()
    }

    suspend fun searchManual(query: String): ManualSearchResult = searcher.search(query)

    suspend fun currentPin(track: Track): ManualPick? = pinner.current(track)

    /** Simpan pilihan (mutlak: dipakai setiap lagu ini diputar/diunduh). Lagu itu langsung dianggap ada. */
    fun pin(
        track: Track,
        pick: ManualPick,
        post: (LibraryNotice) -> Unit,
        /** Dipanggil SETELAH pilihan tersimpan (mis. antrean unduh langsung mengulang lagu yang gagal). */
        onPinned: () -> Unit = {},
    ) {
        scope.launch {
            val notice = pinner.pin(track, pick)
            post(notice)
            if (notice is LibraryNotice.ManualPinned) {
                checker.markAvailable(track)
                availabilityState.update { if (it.isEmpty()) it else it + (track.id.value to Availability.Available) }
                onPinned()
            }
        }
    }

    fun clearPin(
        track: Track,
        post: (LibraryNotice) -> Unit,
    ) {
        scope.launch {
            val notice = pinner.clear(track)
            forgetResolved(track)
            post(notice)
            checker.forget(track)
            availabilityState.update { if (it.isEmpty()) it else it + (track.id.value to Availability.Unknown) }
        }
    }
}
