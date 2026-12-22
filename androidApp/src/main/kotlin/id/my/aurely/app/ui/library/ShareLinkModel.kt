package id.my.aurely.app.ui.library

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.share.ShareErrors
import id.my.aurely.shared.share.ShareFailure
import id.my.aurely.shared.share.ShareMode
import id.my.aurely.shared.share.SharePrepared
import id.my.aurely.shared.share.ShareService
import id.my.aurely.shared.share.SharedLink
import id.my.aurely.shared.share.fanCovers
import id.my.aurely.shared.share.prepareForShare
import id.my.aurely.shared.share.toShareFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

internal fun songShareKey(track: Track): String = "song:${track.id.value}"

enum class SharePhase { Preview, Creating, Ready, Updating }

data class ShareLinkUi(
    val title: String = "",
    val prepared: SharePrepared? = null,
    val covers: List<String> = emptyList(),
    val phase: SharePhase = SharePhase.Preview,
    val link: SharedLink? = null,
    val error: ShareLinkError? = null,
    val gone: Boolean = false,
    val song: Boolean = false,
    val subtitle: String? = null,
    val accountMode: Boolean = false,
    val confirmRevoke: Boolean = false,
    val revoking: Boolean = false,
    val revoked: Boolean = false,
) {
    val trackCount: Int get() = prepared?.playlist?.tracks?.size ?: 0
}

class ShareLinkModel(
    private val scope: CoroutineScope,
    private val service: ShareService,
) {
    private val state = MutableStateFlow(ShareLinkUi())
    val ui: StateFlow<ShareLinkUi> = state

    private var round = 0

    private var playlistId = ""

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

    private fun autoUpdate(prepared: SharePrepared?) {
        if (prepared == null || playlistId.isEmpty()) return
        val mine = round
        val id = playlistId
        scope.launch {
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
                                now.copy(link = null, gone = true)
                            } else {
                                now.copy(phase = SharePhase.Ready, error = result.error.toShareLinkError())
                            }
                    }
                }
            }
            val after = state.value
            if (round == mine && after.gone && after.phase == SharePhase.Updating) {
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
