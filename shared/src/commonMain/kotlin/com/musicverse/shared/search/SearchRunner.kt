package com.musicverse.shared.search

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.musicLinkService
import com.musicverse.shared.domain.track.parseMusicLink
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * Pelari pencarian/impor (legacy `PlaylistContext.tsx`: `loadPlaylist`, `retry`, `reset`, `restorePlaylist`).
 * Reducer murni [reduceSearch] memegang SEMUA aturan status; kelas ini hanya menjalankan permintaan dan
 * menyuapkan hasilnya sebagai [SearchEvent].
 *
 * - Tiap [submit] membatalkan `Job` lama DAN menaikkan `requestId` (D21-2): hasil terlambat dibuang reducer
 *   walaupun pembatalan `Job` terlambat.
 * - Judul: "Terkait" dicari BERSAMAAN dengan hasil teratas; hasil teratas tampil lebih dulu, "Terkait" menyusul
 *   (PAR-SRCH-03) dan tidak pernah menjadi galat.
 * - Tautan lagu: satu lagu. Tautan playlist: divalidasi dulu (`invalid_url`), lalu dimuat dan DISIMPAN sebagai
 *   playlist terakhir ([LastPlaylistStore]) hanya bila permintaannya masih yang terbaru.
 * - Pembatalan ([MvError.Cancelled]) bukan galat dan tidak tampil.
 *
 * Tidak aman lintas thread untuk pemanggilan metodenya: panggil dari satu thread (UI). [scope] sebaiknya milik layar
 * atau aplikasi dengan `SupervisorJob`; pembatalan scope menghentikan permintaan yang berjalan.
 *
 * Lagu "Terkait" disimpan di [SearchState.related] (tunggal, D21-8); `result.related` dari pelari SELALU kosong.
 * Pakai [resultWithRelated] bila butuh playlist utuh (mis. mencampur ke antrean, PAR-SRCH-09).
 */
class SearchRunner(
    private val scope: CoroutineScope,
    private val source: SearchSource,
    private val lastPlaylist: LastPlaylistStore,
    private val logger: Logger,
) {
    private val mutableState = MutableStateFlow(SearchState<RemotePlaylist>())
    val state: StateFlow<SearchState<RemotePlaylist>> = mutableState.asStateFlow()

    private var job: Job? = null

    /**
     * Mulai permintaan dari isi kolom cari. Mengembalikan false (tanpa mengubah apa pun) bila kolom kosong; validasi
     * pesan "Ketik judul lagu..." milik tampilan.
     */
    fun submit(text: String): Boolean {
        val parsed = classifyImportInput(text)
        val kind = parsed.kindOrNull() ?: return false
        val input =
            when (parsed) {
                is ImportInput.Search -> parsed.query
                is ImportInput.Track -> parsed.url
                ImportInput.Playlist -> text.trimJs()
                ImportInput.Empty -> return false
            }
        start(kind, input)
        return true
    }

    /** "Coba lagi": hanya bila status galat yang boleh diulang; selain itu tidak melakukan apa-apa. */
    fun retry() {
        val current = mutableState.value
        val kind = current.kind ?: return
        if (current.status != SearchStatus.Error || current.failure?.canRetry != true) return
        start(kind, current.input)
    }

    /** Kosongkan (kembali ke jelajah): batalkan permintaan, hapus playlist terakhir (legacy `reset`). */
    fun clear() {
        cancelRunning()
        mutableState.update { reduceSearch(it, SearchEvent.Clear) }
        scope.launchGuarded(logger) { lastPlaylist.clear() }
    }

    /**
     * Pulihkan playlist terakhir saat aplikasi dibuka: tampil sebagai hasil tetapi BUKAN "dibuka" (jelajah tetap
     * tampil) dan tidak ditambah otomatis. Diabaikan bila sementara itu pengguna sudah meminta/menghapus sesuatu.
     */
    fun restoreLast() {
        val startedAt = mutableState.value.requestId
        scope.launchGuarded(logger) {
            val playlist = lastPlaylist.load() ?: return@launchGuarded
            mutableState.update { current ->
                if (current.status == SearchStatus.Idle && current.requestId == startedAt) {
                    reduceSearch(current, SearchEvent.Restore(SearchInputKind.Playlist, playlist.url, playlist))
                } else {
                    current
                }
            }
        }
    }

    /**
     * Tampilkan playlist yang sudah ada di perangkat (mis. dari Koleksi) tanpa memanggil API (legacy
     * `restorePlaylist`) dan MEMBUKA hasilnya di tab Cari (legacy `searchResults.set(true)`). Playlist dengan id yang
     * sama dengan yang sedang tampil dibiarkan; permintaan yang berjalan (milik playlist lain) dibatalkan supaya
     * tidak menimpa pilihan ini.
     */
    fun restore(playlist: RemotePlaylist) {
        if (mutableState.value.result?.id == playlist.id) {
            // Legacy `handleOpen`: `searchResults.set(true)` tetap dijalankan walau playlist sudah aktif.
            mutableState.update { if (it.opened) it else it.copy(openedByUser = true) }
            return
        }
        cancelRunning()
        mutableState.update {
            reduceSearch(it, SearchEvent.Restore(SearchInputKind.Playlist, playlist.url, playlist, open = true))
        }
        if (playlist.kind != PlaylistKind.SearchResult) {
            scope.launchGuarded(logger) { lastPlaylist.save(playlist) }
        }
    }

    private fun cancelRunning() {
        job?.cancel()
        job = null
    }

    private fun start(
        kind: SearchInputKind,
        input: String,
    ) {
        cancelRunning()
        val requestId = mutableState.updateAndGet { reduceSearch(it, SearchEvent.Submit(kind, input)) }.requestId
        job =
            scope.launchGuarded(logger, onError = { error -> fail(requestId, error) }) {
                execute(requestId, kind, input)
            }
    }

    private suspend fun execute(
        requestId: Long,
        kind: SearchInputKind,
        input: String,
    ) {
        when (kind) {
            SearchInputKind.Search -> runSearch(requestId, input)
            SearchInputKind.Track -> runTrack(requestId, input)
            SearchInputKind.Playlist -> runPlaylist(requestId, input)
        }
    }

    private suspend fun runSearch(
        requestId: Long,
        query: String,
    ) {
        coroutineScope<Unit> {
            val related = async { relatedOrEmpty(query) }
            when (val top = source.searchTop(query)) {
                is Outcome.Err -> {
                    related.cancel()
                    fail(requestId, top.error)
                }
                is Outcome.Ok -> {
                    loaded(requestId, buildSearchPlaylist(query, top.value))
                    val metas = related.await()
                    if (metas.isNotEmpty()) {
                        val tracks = buildSearchPlaylist(query, top.value, metas).related
                        mutableState.update { reduceSearch(it, SearchEvent.Related(requestId, tracks)) }
                    }
                }
            }
        }
    }

    private suspend fun runTrack(
        requestId: Long,
        url: String,
    ) {
        when (val result = source.trackByLink(url)) {
            is Outcome.Err -> fail(requestId, result.error)
            is Outcome.Ok -> loaded(requestId, buildSearchPlaylist(url, result.value))
        }
    }

    private suspend fun runPlaylist(
        requestId: Long,
        input: String,
    ) {
        // Apple Music / YouTube Music: tautan dikenali dulu; host-nya benar tetapi bentuknya tak didukung = galat jelas.
        parseMusicLink(input)?.let { link ->
            when (val result = source.fetchLink(link)) {
                is Outcome.Err -> fail(requestId, result.error)
                is Outcome.Ok -> {
                    if (mutableState.value.requestId != requestId) return
                    lastPlaylist.save(result.value)
                    loaded(requestId, result.value)
                }
            }
            return
        }
        if (musicLinkService(input) != null) {
            mutableState.update { reduceSearch(it, SearchEvent.Failed(requestId, unsupportedLinkFailure())) }
            return
        }
        when (val target = validateSpotifyPlaylistUrl(input)) {
            is PlaylistUrlValidation.Invalid ->
                mutableState.update {
                    reduceSearch(it, SearchEvent.Failed(requestId, invalidUrlFailure(target.reason)))
                }
            is PlaylistUrlValidation.Valid ->
                when (val result = source.fetchPlaylist(target)) {
                    is Outcome.Err -> fail(requestId, result.error)
                    is Outcome.Ok -> {
                        // Legacy: yang sudah dibatalkan tidak disimpan dan tidak tampil.
                        if (mutableState.value.requestId != requestId) return
                        lastPlaylist.save(result.value)
                        loaded(requestId, result.value)
                    }
                }
        }
    }

    private suspend fun relatedOrEmpty(query: String): List<PlaybackMetadata> =
        try {
            source.related(query)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyList()
        }

    private fun loaded(
        requestId: Long,
        playlist: RemotePlaylist,
    ) {
        mutableState.update { reduceSearch(it, SearchEvent.Loaded(requestId, playlist)) }
    }

    private fun fail(
        requestId: Long,
        error: MvError,
    ) {
        val failure = searchFailureOf(error) ?: return
        mutableState.update { reduceSearch(it, SearchEvent.Failed(requestId, failure)) }
    }
}

/** Playlist hasil UTUH: [SearchState.result] ditambah [SearchState.related] (mis. untuk mencampur ke antrean). */
fun SearchState<RemotePlaylist>.resultWithRelated(): RemotePlaylist? = result?.copy(related = related)
