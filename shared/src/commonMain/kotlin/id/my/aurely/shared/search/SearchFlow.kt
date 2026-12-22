package id.my.aurely.shared.search

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.domain.track.Track

enum class SearchInputKind {
    Search,

    Track,

    Playlist,
}

enum class SearchStatus { Idle, Loading, Success, Error }

data class SearchFailure(
    val code: String?,
    val message: String? = null,
    val canRetry: Boolean = true,
)

private val SERVER_CODES = setOf("network", "http", "api", "invalid_response")

fun SearchFailure.userMessage(): String =
    when {
        code == null -> "An unexpected error occurred. Try again."
        code in SERVER_CODES -> "The server is having problems. Try again."
        else -> message?.takeIf { it.isNotEmpty() } ?: code
    }

fun SearchInputKind.errorTitle(): String =
    when (this) {
        SearchInputKind.Search -> "Song not found"
        SearchInputKind.Track, SearchInputKind.Playlist -> "Playlist failed to load"
    }

fun failureOf(error: MvError): SearchFailure? =
    when (error) {
        MvError.Cancelled -> null
        is MvError.Network -> SearchFailure(code = "network")
        is MvError.BadResponse -> SearchFailure(code = "invalid_response")
        else -> SearchFailure(code = null)
    }

const val RELATED_LIMIT = MAX_RELATED_IN_PLAYLIST

data class SearchState<R>(
    val status: SearchStatus = SearchStatus.Idle,
    val requestId: Long = 0,
    val kind: SearchInputKind? = null,
    val input: String = "",
    val result: R? = null,
    val related: List<Track> = emptyList(),
    val failure: SearchFailure? = null,
    val fresh: Boolean = false,
    val openedByUser: Boolean = false,
) {
    val opened: Boolean get() = (fresh || openedByUser) && status != SearchStatus.Idle

    val canMixIntoQueue: Boolean get() = kind != SearchInputKind.Playlist

    val errorTitle: String?
        get() = if (status == SearchStatus.Error) (kind ?: SearchInputKind.Search).errorTitle() else null

    val autoAddKey: Long?
        get() = if (status == SearchStatus.Success && fresh && kind == SearchInputKind.Playlist) requestId else null
}

sealed interface SearchEvent<out R> {
    data class Submit(
        val kind: SearchInputKind,
        val input: String,
    ) : SearchEvent<Nothing>

    data object Retry : SearchEvent<Nothing>

    data class Loaded<R>(
        val requestId: Long,
        val result: R,
    ) : SearchEvent<R>

    data class Related(
        val requestId: Long,
        val tracks: List<Track>,
    ) : SearchEvent<Nothing>

    data class Failed(
        val requestId: Long,
        val failure: SearchFailure,
    ) : SearchEvent<Nothing>

    data class Restore<R>(
        val kind: SearchInputKind,
        val input: String,
        val result: R,
        val open: Boolean = false,
    ) : SearchEvent<R>

    data object Clear : SearchEvent<Nothing>
}

fun <R> reduceSearch(
    state: SearchState<R>,
    event: SearchEvent<R>,
): SearchState<R> =
    when (event) {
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
