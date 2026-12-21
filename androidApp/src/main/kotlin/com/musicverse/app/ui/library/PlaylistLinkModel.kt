package com.musicverse.app.ui.library

import com.musicverse.shared.sync.LinkResult
import com.musicverse.shared.sync.PlaylistLinkController
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.SyncLink
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.SyncReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Satu layanan di panel tautan sebuah playlist. [link] = null bila belum tertaut. */
data class PlaylistLinkRow(
    val provider: SyncProvider,
    val signedIn: Boolean,
    val link: SyncLink?,
)

/** Pesan satu kali; teksnya = string resource di UI (domain hanya membawa kode). */
sealed interface PlaylistLinkMessage {
    data class Linked(val provider: SyncProvider, val report: SyncReport) : PlaylistLinkMessage

    data class Unlinked(val provider: SyncProvider) : PlaylistLinkMessage

    /** Hasil "Sinkron sekarang": [report].addedToRemote = lagu MusicVerse yang ditambahkan ke layanan. */
    data class Synced(val report: SyncReport) : PlaylistLinkMessage

    data class NeedsLogin(val provider: SyncProvider) : PlaylistLinkMessage

    data object AlreadyLinked : PlaylistLinkMessage

    data object Network : PlaylistLinkMessage

    /** [detail] = kode galat singkat untuk diagnosis (tanpa rahasia), null bila tidak ada. */
    data class Failed(val detail: String? = null) : PlaylistLinkMessage
}

/** Mode memilih playlist remote. [refs] = null selama memuat. */
data class PlaylistLinkPicker(
    val provider: SyncProvider,
    val refs: List<RemotePlaylistRef>? = null,
)

data class PlaylistLinkUi(
    val localId: String? = null,
    val rows: List<PlaylistLinkRow> = emptyList(),
    /** Ada operasi jaringan berjalan: semua tombol dinonaktifkan. */
    val busy: Boolean = false,
    val picker: PlaylistLinkPicker? = null,
    val message: PlaylistLinkMessage? = null,
)

/**
 * Status panel "Tautkan ke Spotify/YouTube Music" di menu kartu playlist Pustaka. Logikanya ada di
 * [PlaylistLinkController] (shared, teruji); kelas ini hanya menyimpan status layar dan menjalankannya di scope
 * aplikasi, jadi operasi yang sudah dimulai tetap selesai walau sheet ditutup (aman: tautan hanya MENAMBAH lagu dan
 * pembuatan tautan ditolak bila sudah ada).
 */
class PlaylistLinkModel(
    private val scope: CoroutineScope,
    private val controller: PlaylistLinkController,
) {
    private val state = MutableStateFlow(PlaylistLinkUi())
    val ui: StateFlow<PlaylistLinkUi> = state

    /** Buka panel untuk playlist [localId]: muat status tautan dan status masuk tiap layanan. */
    fun open(localId: String) {
        state.value = PlaylistLinkUi(localId = localId)
        reload(localId)
    }

    private fun reload(localId: String) {
        scope.launch {
            val mine = controller.linksOf(localId)
            val rows =
                SyncProvider.entries.map { p ->
                    PlaylistLinkRow(p, controller.signedIn(p), mine.firstOrNull { it.provider == p })
                }
            state.update { if (it.localId == localId) it.copy(rows = rows) else it }
        }
    }

    fun consumeMessage() = state.update { it.copy(message = null) }

    /** Buat playlist baru di layanan [provider] dari playlist ini, lalu tautkan. */
    fun exportNew(provider: SyncProvider) {
        val localId = state.value.localId ?: return
        run(localId, provider) { controller.exportNew(localId, provider) }
    }

    /** Mulai memilih playlist yang sudah ada di [provider]. */
    fun startPick(provider: SyncProvider) {
        val localId = state.value.localId ?: return
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null, picker = PlaylistLinkPicker(provider)) }
        scope.launch {
            when (val r = controller.remotePlaylists(provider)) {
                is LinkResult.Ok ->
                    state.update { if (it.localId == localId) it.copy(busy = false, picker = PlaylistLinkPicker(provider, r.value)) else it }
                else ->
                    state.update {
                        if (it.localId == localId) it.copy(busy = false, picker = null, message = r.toMessage(provider)) else it
                    }
            }
        }
    }

    fun cancelPick() = state.update { it.copy(picker = null) }

    fun linkExisting(
        provider: SyncProvider,
        ref: RemotePlaylistRef,
    ) {
        val localId = state.value.localId ?: return
        run(localId, provider) { controller.linkExisting(localId, provider, ref) }
    }

    /** Sinkron semua tautan playlist ini sekarang (dorong lagu baru ke YouTube Music / Spotify). */
    fun syncNow() {
        val localId = state.value.localId ?: return
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val message =
                when (val r = controller.syncNow(localId)) {
                    is LinkResult.Ok -> PlaylistLinkMessage.Synced(r.value)
                    LinkResult.NeedsLogin ->
                        PlaylistLinkMessage.NeedsLogin(
                            state.value.rows.firstOrNull { it.link != null && !it.signedIn }?.provider ?: SyncProvider.YoutubeMusic,
                        )
                    LinkResult.AlreadyLinked -> PlaylistLinkMessage.AlreadyLinked
                    LinkResult.Network -> PlaylistLinkMessage.Network
                    LinkResult.Failed -> PlaylistLinkMessage.Failed(controller.lastFailure)
                    LinkResult.Cancelled -> null
                }
            state.update { if (it.localId == localId) it.copy(busy = false, message = message) else it }
            reload(localId)
        }
    }

    fun unlink(provider: SyncProvider) {
        val localId = state.value.localId ?: return
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null) }
        scope.launch {
            controller.unlink(localId, provider)
            state.update { if (it.localId == localId) it.copy(busy = false, message = PlaylistLinkMessage.Unlinked(provider)) else it }
            reload(localId)
        }
    }

    private fun run(
        localId: String,
        provider: SyncProvider,
        block: suspend () -> LinkResult<SyncReport>,
    ) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val result = block()
            state.update {
                if (it.localId != localId) {
                    it
                } else {
                    it.copy(busy = false, picker = null, message = result.toMessage(provider))
                }
            }
            reload(localId)
        }
    }

    private fun LinkResult<*>.toMessage(provider: SyncProvider): PlaylistLinkMessage? =
        when (this) {
            is LinkResult.Ok -> (value as? SyncReport)?.let { PlaylistLinkMessage.Linked(provider, it) }
            LinkResult.NeedsLogin -> PlaylistLinkMessage.NeedsLogin(provider)
            LinkResult.AlreadyLinked -> PlaylistLinkMessage.AlreadyLinked
            LinkResult.Network -> PlaylistLinkMessage.Network
            LinkResult.Failed -> PlaylistLinkMessage.Failed(controller.lastFailure)
            LinkResult.Cancelled -> null
        }
}
