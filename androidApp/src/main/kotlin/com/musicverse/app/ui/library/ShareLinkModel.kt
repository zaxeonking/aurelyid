package com.musicverse.app.ui.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.share.ShareErrors
import com.musicverse.shared.share.ShareFailure
import com.musicverse.shared.share.ShareMode
import com.musicverse.shared.share.SharePrepared
import com.musicverse.shared.share.ShareService
import com.musicverse.shared.share.SharedLink
import com.musicverse.shared.share.fanCovers
import com.musicverse.shared.share.prepareForShare
import com.musicverse.shared.share.toShareFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Galat bagikan untuk pengguna; teksnya = string resource di UI (domain hanya membawa kode). */
enum class ShareLinkError { RateLimited, TooLarge, Busy, Unsupported, Offline, Timeout, ServerNotReady, KeyRejected, ServerDown, Generic }

internal fun MvError.toShareLinkError(): ShareLinkError =
    if (this is MvError.Unsupported) {
        ShareLinkError.Unsupported
    } else {
        when (ShareErrors.codeOf(this)) {
            ShareErrors.RATE_LIMITED -> ShareLinkError.RateLimited
            ShareErrors.TOO_LARGE -> ShareLinkError.TooLarge
            ShareErrors.BUSY -> ShareLinkError.Busy
            else ->
                // Bukan kode server: pilah penyebab transport supaya pesannya jujur (offline / lambat / server belum dipasang / ...).
                when (toShareFailure()) {
                    ShareFailure.Offline -> ShareLinkError.Offline
                    ShareFailure.Timeout -> ShareLinkError.Timeout
                    ShareFailure.ServerNotReady -> ShareLinkError.ServerNotReady
                    ShareFailure.KeyRejected -> ShareLinkError.KeyRejected
                    ShareFailure.ServerDown -> ShareLinkError.ServerDown
                    ShareFailure.BadReply, ShareFailure.Unknown -> ShareLinkError.Generic
                }
        }
    }

/** Kunci catatan tautan untuk satu lagu (dipakai sebagai `playlistId` di [ShareLinkModel.open]). */
internal fun songShareKey(track: Track): String = "song:${track.id.value}"

enum class SharePhase { Preview, Creating, Ready, Updating }

data class ShareLinkUi(
    val title: String = "",
    /** null = tidak ada lagu yang bisa dibagikan (kosong, atau semuanya lagu berkas perangkat). */
    val prepared: SharePrepared? = null,
    /** Sampai 3 sampul berbeda (https) untuk kipas pratinjau. */
    val covers: List<String> = emptyList(),
    val phase: SharePhase = SharePhase.Preview,
    val link: SharedLink? = null,
    val error: ShareLinkError? = null,
    /** True bila tautan lama playlist ini ternyata sudah mati/kedaluwarsa (catatannya dibuang; tautan baru dibuat otomatis). */
    val gone: Boolean = false,
    /** True bila yang dibagikan SATU LAGU (bukan playlist): sheet memakai teks dan pratinjau lagu. */
    val song: Boolean = false,
    /** Baris kecil di bawah judul pratinjau (artis untuk lagu); null = jumlah lagu. */
    val subtitle: String? = null,
    /** True bila bagikan memakai database AKUN (sudah login Google); false = tanpa akun. Menentukan teks catatan dan galat. */
    val accountMode: Boolean = false,
    /** Menunggu konfirmasi "Matikan tautan". */
    val confirmRevoke: Boolean = false,
    /** Sedang mematikan tautan di server. */
    val revoking: Boolean = false,
    /** Tautan baru saja dimatikan (sheet kembali ke tombol "Buat tautan"). */
    val revoked: Boolean = false,
) {
    val trackCount: Int get() = prepared?.playlist?.tracks?.size ?: 0
}

/**
 * Status sheet "Bagikan tautan". Logika bagikan ada di [ShareService] (shared, teruji); kelas ini hanya menyimpan
 * status layar dan menjalankannya di scope aplikasi. Tautan TIDAK dibuat saat sheet dibuka, hanya saat pengguna
 * menekan "Buat tautan" (membuka lalu menutup sheet tidak meninggalkan baris sampah di database dan tidak memakan
 * jatah laju per jam). Tautan yang sudah jadi tetap tercatat (token kelola) walau sheet ditutup di tengah jalan.
 */
class ShareLinkModel(
    private val scope: CoroutineScope,
    private val service: ShareService,
) {
    private val state = MutableStateFlow(ShareLinkUi())
    val ui: StateFlow<ShareLinkUi> = state

    /** Token putaran: hasil jaringan dari sheet lama tidak boleh menimpa sheet baru. */
    private var round = 0

    /** Id playlist lokal yang sedang ditampilkan di sheet (kosong = tidak diketahui). */
    private var playlistId = ""

    /**
     * Bagikan SATU lagu: di server tetap satu "playlist" berisi satu lagu (tanpa perubahan database). Kunci catatan
     * `song:<id lagu>` membuat lagu yang sama memakai ulang tautannya (diperbarui otomatis, diperpanjang 30 hari).
     */
    fun openSong(track: Track) {
        open(track.title, listOf(track), playlistId = songShareKey(track), song = true, subtitle = track.artistText.trim().ifEmpty { null })
    }

    fun open(
        name: String,
        tracks: List<Track>,
        playlistId: String = "",
        song: Boolean = false,
        subtitle: String? = null,
    ) {
        round++
        this.playlistId = playlistId
        val prepared = prepareForShare(name, tracks)
        val covers = fanCovers(tracks.map { it.coverUrl })
        state.value =
            ShareLinkUi(
                title = prepared?.playlist?.title ?: name.trim(),
                prepared = prepared,
                covers = covers,
                song = song,
                subtitle = subtitle,
                accountMode = service.activeMode() == ShareMode.Account,
            )
        autoUpdate(prepared)
    }

    /**
     * Playlist ini sudah pernah dibagikan dari perangkat ini (atau dari perangkat lain di akun yang sama): tautan lamanya dipakai lagi dan isinya diperbarui OTOMATIS
     * (alamat tetap sama, tanpa tombol). Tidak ada tautan lama = tidak melakukan apa-apa (pengguna menekan "Buat tautan").
     * Jaringan gagal: tautan lama tetap tampil (isinya belum diperbarui) dengan pesan galat.
     */
    private fun autoUpdate(prepared: SharePrepared?) {
        if (prepared == null || playlistId.isEmpty()) return
        val mine = round
        val id = playlistId
        scope.launch {
            // Akun login: tautan yang dibuat di HP lain ikut dicari (ditarik dari akun), supaya tidak membuat tautan kembar.
            val record = service.recordForOrPull(id) ?: return@launch
            val before = state.value
            if (round != mine || before.phase != SharePhase.Preview) return@launch
            state.value = before.copy(phase = SharePhase.Updating, link = service.linkOf(record.code), error = null, gone = false)
            val result = service.update(record.code, prepared.playlist)
            state.update { now ->
                if (round != mine) {
                    now
                } else {
                    when (result) {
                        is Outcome.Ok -> now.copy(phase = SharePhase.Ready)
                        is Outcome.Err ->
                            if (ShareErrors.codeOf(result.error) in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND)) {
                                // Mati / kedaluwarsa (30 hari): dibuatkan baru di bawah, tanpa tombol.
                                now.copy(link = null, gone = true)
                            } else {
                                now.copy(phase = SharePhase.Ready, error = result.error.toShareLinkError())
                            }
                    }
                }
            }
            val after = state.value
            if (round == mine && after.gone && after.phase == SharePhase.Updating) {
                // Tautan lama sudah tidak ada: buat yang baru otomatis. Gagal = kembali ke tombol "Buat tautan" (+ galat).
                val fresh = service.share(prepared.playlist, id)
                state.update { now ->
                    if (round != mine) {
                        now
                    } else {
                        when (fresh) {
                            is Outcome.Ok -> now.copy(phase = SharePhase.Ready, link = fresh.value)
                            is Outcome.Err -> now.copy(phase = SharePhase.Preview, error = fresh.error.toShareLinkError())
                        }
                    }
                }
            }
        }
    }

    fun create() {
        val current = state.value
        val prepared = current.prepared ?: return
        if (current.phase != SharePhase.Preview) return
        val mine = round
        state.update { it.copy(phase = SharePhase.Creating, error = null, gone = false) }
        scope.launch {
            val result = service.share(prepared.playlist, playlistId)
            state.update { now ->
                if (round != mine) {
                    now
                } else {
                    when (result) {
                        is Outcome.Ok -> now.copy(phase = SharePhase.Ready, link = result.value)
                        is Outcome.Err -> now.copy(phase = SharePhase.Preview, error = result.error.toShareLinkError())
                    }
                }
            }
        }
    }

    fun askRevoke() {
        state.update { if (it.phase == SharePhase.Ready && it.link != null) it.copy(confirmRevoke = true, error = null) else it }
    }

    fun cancelRevoke() {
        state.update { it.copy(confirmRevoke = false) }
    }

    /** Matikan tautan yang sedang tampil (hapus datanya di database). Berhasil = kembali ke "Buat tautan"; gagal = galat + tautan tetap. */
    fun revoke() {
        val current = state.value
        val link = current.link ?: return
        if (current.revoking) return
        val mine = round
        state.update { it.copy(revoking = true, confirmRevoke = false, error = null) }
        scope.launch {
            val result = service.revoke(link.code)
            state.update { now ->
                if (round != mine) {
                    now
                } else {
                    val gone =
                        result is Outcome.Ok ||
                            (result is Outcome.Err && ShareErrors.codeOf(result.error) in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND))
                    if (gone) {
                        now.copy(revoking = false, link = null, phase = SharePhase.Preview, revoked = true, gone = false)
                    } else {
                        now.copy(revoking = false, error = (result as Outcome.Err).error.toShareLinkError())
                    }
                }
            }
        }
    }
}
