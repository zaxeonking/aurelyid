package id.my.aurely.shared.library

import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.source.ResolveCache
import id.my.aurely.shared.domain.source.ResolveOptions
import id.my.aurely.shared.domain.source.ResolveOutcome
import id.my.aurely.shared.domain.source.SourceMatcher
import id.my.aurely.shared.domain.source.StoredAudioLookup
import id.my.aurely.shared.domain.source.toWanted
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.isLocalTrackUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val AVAILABILITY_CONCURRENCY = 2
const val AVAILABILITY_GAP_MS = 250L
const val AVAILABILITY_TTL_MS = 12L * 60L * 60L * 1000L
const val AVAILABILITY_MAX_ENTRIES = 2000

enum class Availability {
    Unknown,
    Checking,
    Available,
    Unavailable,
}

enum class ProbeResult { Available, Unavailable, Unknown }

fun interface AvailabilityProbe {
    suspend fun check(track: Track): ProbeResult
}

fun ResolveOutcome.toProbeResult(): ProbeResult = if (this == ResolveOutcome.Ok) ProbeResult.Available else ProbeResult.Unavailable

fun availabilityKey(track: Track): String = ResolveCache.cacheKeyOf(track.toWanted())

class AvailabilityCache(
    private val clock: Clock,
    private val ttlMs: Long = AVAILABILITY_TTL_MS,
    private val maxEntries: Int = AVAILABILITY_MAX_ENTRIES,
) {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Long>()

    suspend fun hasFresh(key: String): Boolean =
        mutex.withLock {
            val at = entries[key] ?: return@withLock false
            if (clock.nowMs() - at >= ttlMs) {
                entries.remove(key)
                false
            } else {
                true
            }
        }

    suspend fun remember(key: String) =
        mutex.withLock {
            entries.remove(key)
            entries[key] = clock.nowMs()
            while (entries.size > maxEntries) {
                val oldest = entries.keys.first()
                entries.remove(oldest)
            }
        }

    suspend fun forget(key: String) {
        mutex.withLock { entries.remove(key) }
    }

    suspend fun size(): Int = mutex.withLock { entries.size }
}

class AvailabilityChecker(
    private val probe: AvailabilityProbe,
    private val cache: AvailabilityCache,
    private val concurrency: Int = AVAILABILITY_CONCURRENCY,
    private val gapMs: Long = AVAILABILITY_GAP_MS,
    private val keyOf: (Track) -> String = ::availabilityKey,
) {
    suspend fun check(
        tracks: List<Track>,
        onUpdate: (trackId: String, state: Availability) -> Unit,
    ) {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) groups.getOrPut(keyOf(track)) { ArrayList() }.add(track)
        if (groups.isEmpty()) return
        val queue = Channel<Pair<String, List<Track>>>(Channel.UNLIMITED)
        for ((key, list) in groups) queue.trySend(key to list)
        queue.close()
        coroutineScope {
            repeat(concurrency.coerceAtLeast(1)) {
                launch {
                    for ((key, list) in queue) {
                        if (cache.hasFresh(key)) {
                            for (t in list) onUpdate(t.id.value, Availability.Available)
                            continue
                        }
                        for (t in list) onUpdate(t.id.value, Availability.Checking)
                        val result = safeProbe(list.first())
                        if (result == ProbeResult.Available) cache.remember(key)
                        val state =
                            when (result) {
                                ProbeResult.Available -> Availability.Available
                                ProbeResult.Unavailable -> Availability.Unavailable
                                ProbeResult.Unknown -> Availability.Unknown
                            }
                        for (t in list) onUpdate(t.id.value, state)
                        delay(gapMs)
                    }
                }
            }
        }
    }

    suspend fun markAvailable(track: Track) = cache.remember(keyOf(track))

    suspend fun forget(track: Track) = cache.forget(keyOf(track))

    private suspend fun safeProbe(track: Track): ProbeResult =
        try {
            probe.check(track)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            ProbeResult.Unknown
        } catch (e: Exception) {
            ProbeResult.Unknown
        }
}

data class AvailabilitySummary(
    val total: Int,
    val available: Int,
    val unavailable: Int,
    val checking: Int,
    val unknown: Int,
) {
    val done: Int get() = available + unavailable
    val finished: Boolean get() = checking == 0

    val needsAttention: Boolean get() = unavailable > 0 || unknown > 0 || checking > 0
}

fun summarizeAvailability(
    tracks: List<Track>,
    states: Map<String, Availability>,
): AvailabilitySummary {
    var available = 0
    var unavailable = 0
    var checking = 0
    var unknown = 0
    for (track in tracks) {
        when (states[track.id.value] ?: Availability.Unknown) {
            Availability.Available -> available++
            Availability.Unavailable -> unavailable++
            Availability.Checking -> checking++
            Availability.Unknown -> unknown++
        }
    }
    return AvailabilitySummary(tracks.size, available, unavailable, checking, unknown)
}

fun isTrackLocked(
    checking: Boolean,
    state: Availability?,
): Boolean = checking && state != Availability.Available

fun unavailableTracks(
    tracks: List<Track>,
    states: Map<String, Availability>,
): List<Track> = tracks.filter { states[it.id.value] == Availability.Unavailable }

class MatcherAvailabilityProbe(
    private val matcher: SourceMatcher,
    private val stored: StoredAudioLookup,
) : AvailabilityProbe {
    override suspend fun check(track: Track): ProbeResult {
        if (isLocalTrackUrl(track.externalUrl)) {
            return if (stored.local(track) != null) ProbeResult.Available else ProbeResult.Unavailable
        }
        if (stored.downloaded(track) != null) return ProbeResult.Available
        return matcher.resolve(track.toWanted(), ResolveOptions(searchOnly = true)).outcome.toProbeResult()
    }
}
