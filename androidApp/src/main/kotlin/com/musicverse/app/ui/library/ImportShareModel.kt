package com.musicverse.app.ui.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.library.saveSourcePlaylist
import com.musicverse.shared.share.ShareErrors
import com.musicverse.shared.share.ShareFailure
import com.musicverse.shared.share.ShareService
import com.musicverse.shared.share.fanCovers
import com.musicverse.shared.share.toShareFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportShareError { NotFound, RateLimited, Invalid, Unsupported, Offline, Timeout, ServerNotReady, KeyRejected, ServerDown, Generic }

internal fun MvError.toImportShareError(): ImportShareError =
    if (this is MvError.Unsupported) {
        ImportShareError.Unsupported
    } else {
        when (ShareErrors.codeOf(this)) {
            ShareErrors.NOT_FOUND -> ImportShareError.NotFound
            ShareErrors.RATE_LIMITED -> ImportShareError.RateLimited
            ShareErrors.INVALID -> ImportShareError.Invalid
            else ->
                when (toShareFailure()) {
                    ShareFailure.Offline -> ImportShareError.Offline
                    ShareFailure.Timeout -> ImportShareError.Timeout
                    ShareFailure.ServerNotReady -> ImportShareError.ServerNotReady
                    ShareFailure.KeyRejected -> ImportShareError.KeyRejected
                    ShareFailure.ServerDown -> ImportShareError.ServerDown
                    ShareFailure.BadReply, ShareFailure.Unknown -> ImportShareError.Generic
                }
        }
    }

/** Hasil simpan. [merged] = playlist dengan sumber/nama sama sudah ada, lagu barunya digabung ke sana. */
data class ImportSaved(
    val playlistId: String,
    val name: String,
    val added: Int,
    val merged: Boolean,
)

data class ImportShareUi(
    val code: String? = null,
    val loading: Boolean = false,
    val title: String = "",
    val tracks: List<Track> = emptyList(),
    val error: ImportShareError? = null,
    val saving: Boolean = false,
    val saved: ImportSaved? = null,
    val saveFailed: Boolean = false,
) {
    /** 3 sampul untuk kipas pratinjau (sama dengan sheet pengirim); sampul unik yang kurang diulang, bukan dikosongkan. */
    val covers: List<String>
        get() = fanCovers(tracks.map { it.coverUrl })
}

/**
 * Status layar "Impor playlist" (rute `/p/<kode>`). Membuka tautan hanya MENGAMBIL dan menampilkan pratinjau; playlist
 * baru masuk Pustaka setelah pengguna menekan "Simpan ke Pustaka". Menyimpan memakai [saveSourcePlaylist] dengan
 * `sourceId = "share:<kode>"`: tautan yang sama diimpor lagi = hanya menambah lagu baru ke playlist yang sama, dan
 * playlist ber-NAMA sama yang sudah ada menerima lagunya (aturan anti-kembar yang sama dengan jalur impor lain).
 * `refreshSourceOf` menolak sumber `share:` (bukan ID Spotify), jadi tidak ada tombol "Segarkan" yang menyesatkan.
 */
class ImportShareModel(
    private val scope: CoroutineScope,
    private val service: ShareService,
    private val mine: UserPlaylistRepository,
    /** Dipanggil (thread scope) sesudah playlist bagikan BERHASIL disimpan ke Pustaka; dipakai untuk langganan push pembaruan. */
    private val onSaved: (code: String) -> Unit = {},
) {
    private val state = MutableStateFlow(ImportShareUi())
    val ui: StateFlow<ImportShareUi> = state

    /**
     * Buka [code]. Model ini hidup selama aplikasi, jadi setiap layar dibuka tautan DIPERIKSA ULANG ke server: tautan yang
     * dicabut sesudah dibuka pertama kali tidak boleh tetap tampil dari status lama. Kode yang sama dan sudah termuat tetap
     * ditampilkan selagi diperiksa (tanpa layar memuat); tautan ternyata mati = diganti pesan galat, galat jaringan =
     * tampilan lama dipertahankan. Pemeriksaan yang masih berjalan untuk kode yang sama tidak diulang.
     */
    fun load(code: String) {
        val now = state.value
        if (now.code == code && now.loading) return
        if (checking == code) return
        val hasContent = now.code == code && now.error == null && now.tracks.isNotEmpty()
        if (!hasContent) state.value = ImportShareUi(code = code, loading = true)
        fetch(code, keepOnSoftError = hasContent)
    }

    /** Kode yang sedang diperiksa ulang di belakang layar (tampilan lama masih ditampilkan). */
    private var checking: String? = null

    /**
     * Periksa ulang [code] diam-diam (tanpa layar memuat) bila isinya sedang tampil: dipanggil berkala selama layar terbuka
     * dan saat tautan yang sama diketuk lagi. Dicabut = layar langsung berganti jadi "Tautan tidak berlaku".
     * Tidak melakukan apa pun bila layar menampilkan kode lain, sedang memuat, galat, atau pemeriksaan masih berjalan.
     */
    fun recheck(code: String) {
        val now = state.value
        if (now.code != code || now.loading || now.error != null || now.tracks.isEmpty() || checking == code) return
        fetch(code, keepOnSoftError = true)
    }

    fun retry() {
        val code = state.value.code ?: return
        if (state.value.loading) return
        state.value = ImportShareUi(code = code, loading = true)
        fetch(code)
    }

    private fun fetch(
        code: String,
        keepOnSoftError: Boolean = false,
    ) {
        if (keepOnSoftError) checking = code
        scope.launch {
            val result = service.open(code)
            if (checking == code) checking = null
            state.update { now ->
                if (now.code != code) {
                    now
                } else {
                    when (result) {
                        is Outcome.Ok ->
                            now.copy(
                                loading = false,
                                title = result.value.title,
                                tracks = result.value.tracks.mapIndexed { i, t -> t.toTrack(TrackId("sh-$code-$i")) },
                            )
                        is Outcome.Err -> {
                            val error = result.error.toImportShareError()
                            when {
                                // Tautan sudah dicabut/kedaluwarsa: buang isi lama sepenuhnya.
                                keepOnSoftError && (error == ImportShareError.NotFound || error == ImportShareError.Invalid) ->
                                    ImportShareUi(code = code, error = error)
                                // Hanya gagal memeriksa (offline, timeout, server sibuk): tampilan lama tetap.
                                keepOnSoftError -> now.copy(loading = false)
                                else -> now.copy(loading = false, error = error)
                            }
                        }
                    }
                }
            }
        }
    }

    fun save() {
        val now = state.value
        val code = now.code ?: return
        if (now.saving || now.tracks.isEmpty()) return
        state.update { it.copy(saving = true, saveFailed = false) }
        scope.launch {
            val result = saveSourcePlaylist(mine, "share:$code", now.title, now.tracks)
            state.update { cur ->
                if (cur.code != code) {
                    cur
                } else {
                    when (result) {
                        is Outcome.Ok ->
                            cur.also { runCatching { onSaved(code) } }.copy(
                                saving = false,
                                saved = ImportSaved(result.value.playlist.id, result.value.playlist.name, result.value.added, result.value.existed),
                            )
                        is Outcome.Err -> cur.copy(saving = false, saveFailed = true)
                    }
                }
            }
        }
    }
}
