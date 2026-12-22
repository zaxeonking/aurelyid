package id.my.aurely.shared.search

import id.my.aurely.shared.core.coroutines.launchGuarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.PlaylistUrlValidation
import id.my.aurely.shared.domain.track.musicLinkService
import id.my.aurely.shared.domain.track.parseMusicLink
import id.my.aurely.shared.domain.track.validateSpotifyPlaylistUrl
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

class SearchRunner(
    private val scope: CoroutineScope,
    private val source: SearchSource,
    private val lastPlaylist: LastPlaylistStore,
    private val logger: Logger,
) {
    private val mutableState = MutableStateFlow(SearchState<RemotePlaylist>())
    val state: StateFlow<SearchState<RemotePlaylist>> = mutableState.asStateFlow()

    private var job: Job? = null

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

    fun retry() {
        val current = mutableState.value
        val kind = current.kind ?: return
        if (current.status != SearchStatus.Error || current.failure?.canRetry != true) return
        start(kind, current.input)
    }

    fun clear() {
        cancelRunning()
        mutableState.update { reduceSearch(it, SearchEvent.Clear) }
        scope.launchGuarded(logger) { lastPlaylist.clear() }
    }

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

    fun restore(playlist: RemotePlaylist) {
        if (mutableState.value.result?.id == playlist.id) {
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

fun SearchState<RemotePlaylist>.resultWithRelated(): RemotePlaylist? = result?.copy(related = related)
