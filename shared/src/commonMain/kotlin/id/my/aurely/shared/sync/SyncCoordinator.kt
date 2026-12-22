package id.my.aurely.shared.sync

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ProviderSyncStatus {
    Done,

    NeedsLogin,

    NetworkError,

    Failed,

    NothingToDo,
}

data class ProviderSyncResult(
    val provider: SyncProvider,
    val status: ProviderSyncStatus,
    val linksTotal: Int,
    val linksDone: Int,
    val addedToLocal: Int,
    val addedToRemote: Int,
    val unmatched: Int,
    val skipped: List<SkippedTrack> = emptyList(),
)

data class SyncRunSummary(
    val results: List<ProviderSyncResult>,
    val finishedAtMs: Long,
) {
    val addedToLocal: Int get() = results.sumOf { it.addedToLocal }
    val addedToRemote: Int get() = results.sumOf { it.addedToRemote }
    val skipped: List<SkippedTrack> get() = results.flatMap { it.skipped }
    val needsLogin: List<SyncProvider> get() = results.filter { it.status == ProviderSyncStatus.NeedsLogin }.map { it.provider }

    val shouldRetry: Boolean get() = results.any { it.status == ProviderSyncStatus.NetworkError }
}

internal fun MvError.isLocalPlaylistMissing(): Boolean = this is MvError.BadResponse && detail == "sync_local_missing"

internal fun MvError.isAuthFailure(): Boolean =
    this == MvError.PermissionDenied || (this is MvError.BadResponse && (detail == "http_401" || detail == "http_403"))

class SyncCoordinator(
    private val links: SyncLinkStore,
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val syncLink: suspend (SyncLink, RemoteLibraryProvider) -> AppResult<SyncReport>,
    private val clock: Clock,
) {
    private val lock = Mutex()

    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }

    suspend fun syncAll(): SyncRunSummary =
        lock.withLock {
            val all = links.links()
            val results =
                SyncProvider.entries.map { provider ->
                    syncProvider(provider, all.filter { it.provider == provider })
                }
            SyncRunSummary(results, clock.nowMs())
        }

    private suspend fun syncProvider(
        provider: SyncProvider,
        mine: List<SyncLink>,
    ): ProviderSyncResult {
        fun result(
            status: ProviderSyncStatus,
            done: Int = 0,
            local: Int = 0,
            remote: Int = 0,
            unmatched: Int = 0,
            skipped: List<SkippedTrack> = emptyList(),
        ) = ProviderSyncResult(provider, status, mine.size, done, local, remote, unmatched, skipped)

        if (mine.isEmpty()) return result(ProviderSyncStatus.NothingToDo)
        val remoteApi = providers[provider] ?: return result(ProviderSyncStatus.Failed)
        if (!isSignedIn(provider)) return result(ProviderSyncStatus.NeedsLogin)

        var done = 0
        var local = 0
        var remote = 0
        var unmatched = 0
        val skipped = ArrayList<SkippedTrack>()
        var firstFailure: ProviderSyncStatus? = null
        for (link in mine) {
            when (val r = syncLink(link, remoteApi)) {
                is Outcome.Ok -> {
                    done++
                    local += r.value.addedToLocal
                    remote += r.value.addedToRemote
                    unmatched += r.value.unmatched
                    skipped += r.value.skipped
                }
                is Outcome.Err -> {
                    if (r.error.isLocalPlaylistMissing()) {
                        links.delete(link.localId, link.provider)
                        continue
                    }
                    val status =
                        when {
                            r.error.isAuthFailure() -> ProviderSyncStatus.NeedsLogin
                            r.error is MvError.Network -> ProviderSyncStatus.NetworkError
                            r.error == MvError.Cancelled -> return result(ProviderSyncStatus.Failed, done, local, remote, unmatched, skipped)
                            else -> ProviderSyncStatus.Failed
                        }
                    if (firstFailure == null) firstFailure = status
                    if (status != ProviderSyncStatus.Failed) {
                        return result(status, done, local, remote, unmatched, skipped)
                    }
                }
            }
        }
        return result(firstFailure ?: ProviderSyncStatus.Done, done, local, remote, unmatched, skipped)
    }
}
