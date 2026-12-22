package id.my.aurely.shared.home

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlin.random.Random

const val SPEED_DIAL_KEY = "mv2:speed-dial:v1"

const val SPEED_DIAL_SURPRISE_KEY = "mv2:speed-dial-surprise:v1"

const val SPEED_DIAL_MAX_PINS = 27

const val SPEED_DIAL_TILE_LIMIT = SPEED_DIAL_MAX_PINS - 1

const val SPEED_DIAL_MIN_TO_SHOW = 4

enum class PinResult { Pinned, Unpinned, Full }

fun mergeSpeedDial(
    pins: List<Track>,
    recommendations: List<Track>,
    limit: Int = SPEED_DIAL_TILE_LIMIT,
): List<Track> {
    val pinned = enrichSpeedDialPins(pins.distinctBy(::radioTrackKey), recommendations)
    return (pinned + recommendations).distinctBy(::radioTrackKey).take(maxOf(limit, pinned.size))
}

fun enrichSpeedDialPins(
    pins: List<Track>,
    fresh: List<Track>,
): List<Track> {
    if (pins.isEmpty() || fresh.isEmpty()) return pins
    val byKey = HashMap<String, Track>()
    for (t in fresh) byKey.putIfAbsent(radioTrackKey(t), t)
    return pins.map { pin ->
        val other = byKey[radioTrackKey(pin)] ?: return@map pin
        pin.copy(
            title = other.title.ifBlank { pin.title },
            artistText = other.artistText.ifBlank { pin.artistText },
            album = other.album.ifBlank { pin.album },
            durationSeconds = other.durationSeconds ?: pin.durationSeconds,
            coverUrl = other.coverUrl?.takeIf { it.isNotBlank() } ?: pin.coverUrl,
            isrc = other.isrc?.takeIf { it.isNotBlank() } ?: pin.isrc,
        )
    }
}

fun shouldShowSurprise(itemCount: Int): Boolean = itemCount > 0

fun pickSurprise(
    items: List<Track>,
    random: Random = Random.Default,
    previous: String? = null,
): Track? {
    if (items.isEmpty()) return null
    val pool = if (previous != null && items.size > 1) items.filter { radioTrackKey(it) != previous }.ifEmpty { items } else items
    return pool[random.nextInt(pool.size)]
}

sealed interface SurpriseTarget {
    val key: String

    data class Song(
        val track: Track,
    ) : SurpriseTarget {
        override val key: String get() = radioTrackKey(track)
    }

    data class Link(
        val link: PinnedLink,
    ) : SurpriseTarget {
        override val key: String get() = "link:${link.key}"
    }
}

fun pickSurpriseTarget(
    tracks: List<Track>,
    links: List<PinnedLink>,
    random: Random = Random.Default,
    previous: String? = null,
): SurpriseTarget? {
    val all: List<SurpriseTarget> = links.map { SurpriseTarget.Link(it) } + tracks.map { SurpriseTarget.Song(it) }
    if (all.isEmpty()) return null
    val pool = if (previous != null && all.size > 1) all.filter { it.key != previous }.ifEmpty { all } else all
    return pool[random.nextInt(pool.size)]
}

fun pickSurpriseSeed(
    tracks: List<Track>,
    random: Random = Random.Default,
): Track? {
    val usable = tracks.filter { it.title.isNotBlank() }
    if (usable.isEmpty()) return null
    return usable[random.nextInt(usable.size)]
}

class SpeedDialGate {
    internal val lock = Mutex()
    internal var trackCount: suspend () -> Int = { 0 }
    internal var linkCount: suspend () -> Int = { 0 }
}

class SpeedDialPins(
    private val store: KeyValueStore,
    private val gate: SpeedDialGate = SpeedDialGate(),
) {
    private val lock get() = gate.lock
    private val state = MutableStateFlow<List<Track>>(emptyList())
    private val surprise = MutableStateFlow(false)
    private var loaded = false

    init {
        gate.trackCount = {
            ensureLoaded()
            state.value.size
        }
    }

    val surprisePinned: StateFlow<Boolean> get() = surprise

    val pins: StateFlow<List<Track>> get() = state

    suspend fun restore() = lock.withLock { ensureLoaded() }

    suspend fun read(): List<Track> = lock.withLock { ensureLoaded(); state.value }

    fun isPinned(track: Track): Boolean = state.value.any { radioTrackKey(it) == radioTrackKey(track) }

    suspend fun toggle(track: Track): PinResult =
        lock.withLock {
            ensureLoaded()
            val key = radioTrackKey(track)
            if (key.isBlank() || key == "|") return@withLock PinResult.Full
            val current = state.value
            val next: List<Track>
            val result: PinResult
            if (current.any { radioTrackKey(it) == key }) {
                next = current.filterNot { radioTrackKey(it) == key }
                result = PinResult.Unpinned
            } else {
                if (current.size + gate.linkCount() >= SPEED_DIAL_MAX_PINS) return@withLock PinResult.Full
                next = current + track
                result = PinResult.Pinned
            }
            state.value = next
            store.set(SPEED_DIAL_KEY, JsonArray(next.map(::trackToJson)).toString())
            result
        }

    suspend fun moveToFront(track: Track): Boolean =
        lock.withLock {
            ensureLoaded()
            val key = radioTrackKey(track)
            val current = state.value
            val index = current.indexOfFirst { radioTrackKey(it) == key }
            if (index <= 0) return@withLock false
            val next = listOf(current[index]) + current.filterIndexed { i, _ -> i != index }
            state.value = next
            store.set(SPEED_DIAL_KEY, JsonArray(next.map(::trackToJson)).toString())
            true
        }

    suspend fun setSurprisePinned(pinned: Boolean) =
        lock.withLock {
            ensureLoaded()
            surprise.value = pinned
            if (pinned) store.set(SPEED_DIAL_SURPRISE_KEY, "1") else store.remove(SPEED_DIAL_SURPRISE_KEY)
            Unit
        }

    private suspend fun ensureLoaded() {
        if (loaded) return
        surprise.value = store.get(SPEED_DIAL_SURPRISE_KEY) == "1"
        state.value = parsePins(store.get(SPEED_DIAL_KEY))
        loaded = true
    }
}

fun parsePins(raw: String?): List<Track> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    return array.mapNotNull(::trackFromJson).distinctBy(::radioTrackKey).take(SPEED_DIAL_MAX_PINS)
}
