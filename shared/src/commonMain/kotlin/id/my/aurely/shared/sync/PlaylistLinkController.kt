package id.my.aurely.shared.sync

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.track.Track

sealed interface LinkResult<out T> {
    data class Ok<out T>(
        val value: T,
    ) : LinkResult<T>

    data object NeedsLogin : LinkResult<Nothing>

    data object AlreadyLinked : LinkResult<Nothing>

    data object Network : LinkResult<Nothing>

    data object Failed : LinkResult<Nothing>

    data object Cancelled : LinkResult<Nothing>
}

class PlaylistLinkController(
    private val engine: PlaylistSyncEngine,
    private val links: SyncLinkStore,
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val coordinator: SyncCoordinator,
) {
    var lastFailure: String? = null
        private set

    private fun noteFailure(result: AppResult<*>) {
        if (result is Outcome.Err) lastFailure = result.error.code()
    }

    suspend fun linksOf(localId: String): List<SyncLink> =
        links.links().filter { it.localId == localId }.sortedBy { it.provider.ordinal }

    suspend fun signedIn(provider: SyncProvider): Boolean = isSignedIn(provider)

    suspend fun remotePlaylists(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        lastFailure = null
        return remote.listPlaylists().also { noteFailure(it) }.toLinkResult()
    }

    suspend fun exportNew(
        localId: String,
        provider: SyncProvider,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): LinkResult<SyncReport> =
        create(localId, provider) { remote -> engine.exportLocal(localId, remote, direction) }

    suspend fun linkExisting(
        localId: String,
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): LinkResult<SyncReport> =
        create(localId, provider) { remote -> engine.linkExisting(localId, remote, ref, direction) }

    suspend fun syncNow(localId: String): LinkResult<SyncReport> =
        coordinator.exclusive<LinkResult<SyncReport>> {
            lastFailure = null
            val mine = links.links().filter { it.localId == localId }
            if (mine.isEmpty()) return@exclusive LinkResult.Failed
            var toLocal = 0
            var toRemote = 0
            var unmatched = 0
            val skipped = ArrayList<SkippedTrack>()
            var done = 0
            var firstFailure: LinkResult<SyncReport>? = null
            for (link in mine) {
                val remote = providers[link.provider]
                if (remote == null) {
                    if (firstFailure == null) firstFailure = LinkResult.Failed
                    continue
                }
                if (!isSignedIn(link.provider)) {
                    if (firstFailure == null) firstFailure = LinkResult.NeedsLogin
                    continue
                }
                when (val r = engine.sync(link, remote).also { if (firstFailure == null) noteFailure(it) }.toLinkResult()) {
                    is LinkResult.Ok -> {
                        done++
                        toLocal += r.value.addedToLocal
                        toRemote += r.value.addedToRemote
                        unmatched += r.value.unmatched
                        skipped += r.value.skipped
                    }
                    LinkResult.Cancelled -> return@exclusive LinkResult.Cancelled
                    else -> if (firstFailure == null) firstFailure = r
                }
            }
            val failure = firstFailure
            if (failure != null && done == 0) failure else LinkResult.Ok(SyncReport(toLocal, toRemote, unmatched, skipped))
        }

    suspend fun staleImports(
        localId: String,
        provider: SyncProvider,
    ): LinkResult<List<Track>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val link = links.link(localId, provider) ?: return LinkResult.Failed
        return engine.staleImports(link, remote).toLinkResult()
    }

    suspend fun removeStaleImports(
        localId: String,
        provider: SyncProvider,
        trackIds: Set<String>,
    ): LinkResult<Int> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return coordinator.exclusive<LinkResult<Int>> {
            val link = links.link(localId, provider) ?: return@exclusive LinkResult.Failed
            engine.removeStaleImports(link, remote, trackIds).toLinkResult()
        }
    }

    suspend fun unlink(
        localId: String,
        provider: SyncProvider,
    ) {
        coordinator.exclusive { links.delete(localId, provider) }
    }

    private suspend fun create(
        localId: String,
        provider: SyncProvider,
        run: suspend (RemoteLibraryProvider) -> AppResult<SyncReport>,
    ): LinkResult<SyncReport> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        lastFailure = null
        return coordinator.exclusive {
            if (links.link(localId, provider) != null) {
                LinkResult.AlreadyLinked
            } else {
                run(remote).also { noteFailure(it) }.toLinkResult()
            }
        }
    }
}

private fun MvError.code(): String =
    when (this) {
        is MvError.BadResponse -> detail
        is MvError.Network -> if (timedOut) "timeout" else "network"
        is MvError.Unexpected -> kind
        MvError.Unsupported -> "unsupported"
        else -> this::class.simpleName ?: "error"
    }

private fun <T> AppResult<T>.toLinkResult(): LinkResult<T> =
    when (this) {
        is Outcome.Ok -> LinkResult.Ok(value)
        is Outcome.Err -> error.toLinkFailure()
    }

private fun MvError.toLinkFailure(): LinkResult<Nothing> =
    when {
        isAuthFailure() -> LinkResult.NeedsLogin
        this is MvError.Network -> LinkResult.Network
        this == MvError.Cancelled -> LinkResult.Cancelled
        else -> LinkResult.Failed
    }
