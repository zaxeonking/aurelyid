package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.domain.track.Track

/**
 * Jenis masukan kolom cari (PAR-SRCH-01, legacy `classifyImportInput`: `search | track | playlist`). Aturan
 * KLASIFIKASI-nya (teks apa menjadi jenis apa) ada di `ImportInput.kt` ([classifyImportInput], irisan 21.2).
 * Berkas ini hanya memakai hasilnya.
 */
enum class SearchInputKind {
    /** Judul lagu bebas. */
    Search,

    /** Tautan lagu Spotify. */
    Track,

    /** Tautan playlist Spotify. */
    Playlist,
}

/** `PlaylistStatus` legacy (PAR-SRCH §5): `idle | loading | success | error`. */
enum class SearchStatus { Idle, Loading, Success, Error }

/**
 * Galat pencarian/impor untuk ditampilkan (PAR-SRCH-04). [code] terisi untuk galat API (`network`, `http`, `api`,
 * `invalid_response`, `invalid_url`, `no_audio`, `invalid_query`, ...); null = bukan galat API (tak terduga).
 * [message] = pesan asli dari sumber bila ada. Detail teknis (status HTTP, endpoint) sengaja TIDAK di sini; itu
 * disimpan terpisah untuk diagnosis.
 */
data class SearchFailure(
    val code: String?,
    val message: String? = null,
    val canRetry: Boolean = true,
)

private val SERVER_CODES = setOf("network", "http", "api", "invalid_response")

/** Teks pengguna: kode server -> teks umum; kode lain -> pesan asli (atau kodenya); bukan galat API -> tak terduga. */
fun SearchFailure.userMessage(): String =
    when {
        code == null -> "An unexpected error occurred. Try again."
        code in SERVER_CODES -> "The server is having problems. Try again."
        else -> message?.takeIf { it.isNotEmpty() } ?: code
    }

/** Judul galat (PAR-SRCH-04): pencarian judul "Song not found"; tautan (impor) "Playlist failed to load". */
fun SearchInputKind.errorTitle(): String =
    when (this) {
        SearchInputKind.Search -> "Song not found"
        SearchInputKind.Track, SearchInputKind.Playlist -> "Playlist failed to load"
    }

/**
 * `MvError` -> [SearchFailure]. `Cancelled` = `null`: pembatalan BUKAN galat dan tidak boleh tampil (PAR-SRCH-02).
 * Jaringan/respons buruk memakai kode server; sisanya "tak terduga" (kode null). Semuanya boleh dicoba lagi.
 */
fun failureOf(error: MvError): SearchFailure? =
    when (error) {
        MvError.Cancelled -> null
        is MvError.Network -> SearchFailure(code = "network")
        is MvError.BadResponse -> SearchFailure(code = "invalid_response")
        else -> SearchFailure(code = null)
    }

/**
 * Maks. lagu "Terkait" (PAR-SRCH-03). Legacy memotong 9 di `buildSearchPlaylist` (`related.slice(0, 9)`), jadi nilai
 * ini harus sama dengan `MAX_RELATED_IN_PLAYLIST`; angka 10 di dokumen 02 salah, bukan perilaku legacy.
 */
const val RELATED_LIMIT = MAX_RELATED_IN_PLAYLIST

/**
 * State pencarian/impor satu layar. [R] = hasil utama (playlist/lagu); reducer tidak peduli isinya. [requestId]
 * naik tiap permintaan baru; hasil dengan id lama DIBUANG (padanan `AbortController`: yang dibatalkan tidak boleh
 * tampil). [fresh] = pengguna sendiri yang memintanya (PAR-SRCH-06); pemulihan playlist terakhir `fresh = false`.
 */
data class SearchState<R>(
    val status: SearchStatus = SearchStatus.Idle,
    val requestId: Long = 0,
    val kind: SearchInputKind? = null,
    val input: String = "",
    val result: R? = null,
    val related: List<Track> = emptyList(),
    val failure: SearchFailure? = null,
    val fresh: Boolean = false,
    /**
     * Hasil dibuka pengguna lewat [SearchEvent.Restore] dengan `open = true` (legacy `searchResults.set(true)` saat
     * membuka playlist dari Pustaka). Tidak memengaruhi [autoAddKey]: playlist pulihan tidak ditambah otomatis.
     */
    val openedByUser: Boolean = false,
) {
    /** Hasil dianggap "dibuka" hanya bila pengguna yang memintanya; selain itu tampilan jelajah tetap tampil. */
    val opened: Boolean get() = (fresh || openedByUser) && status != SearchStatus.Idle

    /** Hasil cari judul/tautan lagu boleh dicampur ke antrean berjalan; tautan playlist tidak (PAR-SRCH-09). */
    val canMixIntoQueue: Boolean get() = kind != SearchInputKind.Playlist

    /** Judul galat untuk status [SearchStatus.Error]; null di status lain. */
    val errorTitle: String?
        get() = if (status == SearchStatus.Error) (kind ?: SearchInputKind.Search).errorTitle() else null

    /**
     * Kunci "tambah otomatis saat dibuka" (PAR-SRCH-08): [requestId] bila HANYA hasil playlist baru (bukan pulihan,
     * bukan hasil cari) yang sudah sukses; pemanggil mengingat kunci terakhir yang ditangani supaya "sekali per
     * hasil". null = tidak memenuhi syarat.
     */
    val autoAddKey: Long?
        get() = if (status == SearchStatus.Success && fresh && kind == SearchInputKind.Playlist) requestId else null
}

sealed interface SearchEvent<out R> {
    /** Pengguna meminta. Mengganti permintaan berjalan dan mengosongkan tampilan (kerangka muncul). */
    data class Submit(
        val kind: SearchInputKind,
        val input: String,
    ) : SearchEvent<Nothing>

    /** Coba lagi: hanya berlaku bila ada galat yang [SearchFailure.canRetry]. */
    data object Retry : SearchEvent<Nothing>

    data class Loaded<R>(
        val requestId: Long,
        val result: R,
    ) : SearchEvent<R>

    /** Daftar "Terkait": menyusul tanpa menahan hasil teratas; dibuang bila basi atau kosong; maks. [RELATED_LIMIT]. */
    data class Related(
        val requestId: Long,
        val tracks: List<Track>,
    ) : SearchEvent<Nothing>

    data class Failed(
        val requestId: Long,
        val failure: SearchFailure,
    ) : SearchEvent<Nothing>

    /**
     * Pemulihan playlist: tampil sebagai hasil tapi tidak ditambah otomatis dan tidak disimpan ulang. [open] = false
     * (pemulihan saat aplikasi dibuka) tidak menutup jelajah; true (pengguna membuka playlist dari Pustaka) membukanya.
     */
    data class Restore<R>(
        val kind: SearchInputKind,
        val input: String,
        val result: R,
        val open: Boolean = false,
    ) : SearchEvent<R>

    /** Kosongkan (kembali ke jelajah); membatalkan permintaan berjalan. */
    data object Clear : SearchEvent<Nothing>
}

/** Reducer murni. Id permintaan basi tidak mengubah apa pun (mengembalikan objek yang sama). */
fun <R> reduceSearch(
    state: SearchState<R>,
    event: SearchEvent<R>,
): SearchState<R> =
    when (event) {
        // Legacy `{...prev, status: 'loading'}`: hasil lama dibawa (tidak ditampilkan selama memuat, tetapi tetap
        // tampil di bawah galat bila permintaan baru gagal). `Loaded` menggantinya.
        is SearchEvent.Submit ->
            state.copy(
                status = SearchStatus.Loading,
                requestId = state.requestId + 1,
                kind = event.kind,
                input = event.input,
                failure = null,
                fresh = true,
                openedByUser = false,
            )
        SearchEvent.Retry ->
            if (state.status == SearchStatus.Error && state.failure?.canRetry == true && state.kind != null) {
                reduceSearch(state, SearchEvent.Submit(state.kind, state.input))
            } else {
                state
            }
        is SearchEvent.Loaded ->
            if (event.requestId != state.requestId) {
                state
            } else {
                state.copy(status = SearchStatus.Success, result = event.result, related = emptyList(), failure = null)
            }
        is SearchEvent.Related ->
            if (event.requestId != state.requestId || event.tracks.isEmpty()) {
                state
            } else {
                state.copy(related = event.tracks.take(RELATED_LIMIT))
            }
        is SearchEvent.Failed ->
            if (event.requestId != state.requestId) {
                state
            } else {
                state.copy(status = SearchStatus.Error, failure = event.failure)
            }
        is SearchEvent.Restore ->
            SearchState(
                status = SearchStatus.Success,
                requestId = state.requestId + 1,
                kind = event.kind,
                input = event.input,
                result = event.result,
                fresh = false,
                openedByUser = event.open,
            )
        SearchEvent.Clear -> SearchState(requestId = state.requestId + 1)
    }
