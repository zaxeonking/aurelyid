package id.my.aurely.shared.animatedcover

import id.my.aurely.shared.core.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val ALBUM_HEAD_START_MS = 2_500L

private const val TRACK_CHAIN_MAX_MS = 9_000L

data class AnimatedCover(
    val videoUrl: String,
    val source: String,
    val fallbackUrl: String? = null,
)

fun interface AnimatedCoverSource {
    suspend fun find(
        title: String,
        artist: String,
        album: String,
    ): AnimatedCover?
}

fun interface TrackCoverSource {
    suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): AnimatedCover?
}

class AnimatedCoverRepository(
    private val sources: List<AnimatedCoverSource>,
    private val clock: Clock,
    private val missTtlMs: Long = 6L * 60 * 60 * 1000,
    private val memoSize: Int = 200,
    private val trackSources: List<TrackCoverSource> = emptyList(),
    private val trace: (String) -> Unit = {},
) {
    private class Entry(
        val cover: AnimatedCover?,
        val at: Long,
    )

    private val lock = Mutex()
    private val memo =
        object : LinkedHashMap<String, Entry>(memoSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > memoSize
        }

    suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int? = null,
        spotifyUrl: String? = null,
    ): AnimatedCover? =
        coroutineScope {
            val albumKey = keyOf(title, artist, album)
            val trackKey = if (trackSources.isEmpty()) null else trackKeyOf(title, artist)
            if (trackKey == null) {
                return@coroutineScope albumKey?.let { k -> resolve(k, sources.size) { i -> sources[i].find(title, artist, album) } }
            }
            val albumJob =
                albumKey?.let { k ->
                    async {
                        delay(ALBUM_HEAD_START_MS)
                        resolve(k, sources.size) { i -> sources[i].find(title, artist, album) }
                    }
                }
            val hit =
                try {
                    withTimeoutOrNull(TRACK_CHAIN_MAX_MS) {
                        resolve(trackKey, trackSources.size) { i -> trackSources[i].find(title, artist, album, durationSec, spotifyUrl) }
                    }
                } catch (e: Throwable) {
                    albumJob?.cancel()
                    throw e
                }
            if (hit != null) {
                albumJob?.cancel()
                return@coroutineScope hit
            }
            albumJob?.await()
        }

    private suspend fun resolve(
        key: String,
        count: Int,
        call: suspend (Int) -> AnimatedCover?,
    ): AnimatedCover? {
        lock.withLock {
            memo[key]?.let { e ->
                if (e.cover != null || clock.nowMs() - e.at < missTtlMs) return e.cover
            }
        }
        var failed = false
        var found: AnimatedCover? = null
        for (i in 0 until count) {
            val hit =
                try {
                    call(i)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    trace("animated cover: source failed")
                    null
                }
            if (hit != null) {
                found = hit
                break
            }
        }
        trace("animated cover: ${if (found != null) "found" else "not found"}${if (failed) " (a source failed; not memoized)" else ""}")
        if (found != null || !failed) lock.withLock { memo[key] = Entry(found, clock.nowMs()) }
        return found
    }

    private fun trackKeyOf(
        title: String,
        artist: String,
    ): String? {
        val t = title.trim().lowercase()
        val who = artist.trim().lowercase()
        return if (t.isEmpty() || who.isEmpty()) null else "t|$who|$t"
    }

    private fun keyOf(
        title: String,
        artist: String,
        album: String,
    ): String? {
        val base = album.ifBlank { title }.trim().lowercase()
        val who = artist.trim().lowercase()
        return if (base.isEmpty() || who.isEmpty()) null else "$who|$base"
    }
}
