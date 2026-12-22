package id.my.aurely.app.ui.search

import id.my.aurely.shared.core.coroutines.launchGuarded
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.search.FollowedArtist
import id.my.aurely.shared.search.FollowMerge
import id.my.aurely.shared.search.FollowSeenStore
import id.my.aurely.shared.search.FollowedArtistStore
import id.my.aurely.shared.search.mergeRemoteFollows
import id.my.aurely.shared.search.toggleFollow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FollowedArtistsModel(
    private val scope: CoroutineScope,
    private val store: FollowedArtistStore,
    private val seenStore: FollowSeenStore,
    private val clock: Clock,
    private val logger: Logger,
    private val onChanged: () -> Unit = {},
) {
    private val mutable = MutableStateFlow<List<FollowedArtist>>(emptyList())
    val list: StateFlow<List<FollowedArtist>> = mutable.asStateFlow()

    private val ready = CompletableDeferred<Unit>()
    private val writeLock = Mutex()
    private var started = false

    suspend fun awaitLoaded() {
        start()
        ready.await()
    }

    fun start() {
        if (started) return
        started = true
        scope.launchGuarded(logger) {
            try {
                mutable.value = store.read()
            } finally {
                ready.complete(Unit)
            }
        }
    }

    fun reload() {
        scope.launchGuarded(logger) {
            ready.await()
            writeLock.withLock { mutable.value = store.read() }
        }
    }

    suspend fun mergeRemote(remote: List<Artist>): FollowMerge {
        start()
        ready.await()
        return writeLock.withLock {
            val current = store.read()
            val result = mergeRemoteFollows(current, remote, seenStore.read(), clock.nowMs())
            store.write(result.list)
            seenStore.write(result.seen)
            mutable.value = result.list
            onChanged()
            result
        }
    }

    fun toggle(
        artist: Artist,
        onResult: (following: Boolean) -> Unit = {},
    ) {
        start()
        scope.launchGuarded(logger) {
            ready.await()
            val result = toggleFollow(mutable.value, artist, clock.nowMs())
            mutable.value = result.list
            onResult(result.following)
            writeLock.withLock { store.write(mutable.value) }
            onChanged()
        }
    }
}
