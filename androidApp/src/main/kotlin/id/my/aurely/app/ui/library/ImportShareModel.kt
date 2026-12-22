package id.my.aurely.app.ui.library

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.library.saveSourcePlaylist
import id.my.aurely.shared.share.ShareErrors
import id.my.aurely.shared.share.ShareFailure
import id.my.aurely.shared.share.ShareService
import id.my.aurely.shared.share.fanCovers
import id.my.aurely.shared.share.toShareFailure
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
    val covers: List<String>
        get() = fanCovers(tracks.map { it.coverUrl })
}

class ImportShareModel(
    private val scope: CoroutineScope,
    private val service: ShareService,
    private val mine: UserPlaylistRepository,
    private val onSaved: (code: String) -> Unit = {},
) {
    private val state = MutableStateFlow(ImportShareUi())
    val ui: StateFlow<ImportShareUi> = state

    fun load(code: String) {
        val now = state.value
        if (now.code == code && now.loading) return
        if (checking == code) return
        val hasContent = now.code == code && now.error == null && now.tracks.isNotEmpty()
        if (!hasContent) state.value = ImportShareUi(code = code, loading = true)
        fetch(code, keepOnSoftError = hasContent)
    }

    private var checking: String? = null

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
                                keepOnSoftError && (error == ImportShareError.NotFound || error == ImportShareError.Invalid) ->
                                    ImportShareUi(code = code, error = error)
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
