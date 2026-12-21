package com.musicverse.shared.home

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlin.random.Random

/** Kunci KV baru (fitur baru): larik objek lagu yang disematkan ke Speed dial, urutan sematan. */
const val SPEED_DIAL_KEY = "mv2:speed-dial:v1"

/** Kunci KV baru: "1" bila petak Kejutan disematkan (Speed dial tampil walau belum ada lagu). */
const val SPEED_DIAL_SURPRISE_KEY = "mv2:speed-dial-surprise:v1"

/**
 * Maks. sematan Speed dial, SATU batas untuk semuanya (lagu, playlist, Koleksi, artis, album), sama dengan Metrolist
 * (`MAX_PINNED_ITEMS = 27`). Petak "Kejutan" mengambil satu dari total petak.
 */
const val SPEED_DIAL_MAX_PINS = 27

/** Maks. petak yang tampil (tidak termasuk petak Kejutan); sematan tidak pernah terpotong oleh batas ini. */
const val SPEED_DIAL_TILE_LIMIT = SPEED_DIAL_MAX_PINS - 1

/** Speed dial tampil bila ada sematan atau minimal sebanyak ini lagu rekomendasi. */
const val SPEED_DIAL_MIN_TO_SHOW = 4

enum class PinResult { Pinned, Unpinned, Full }

/**
 * Susunan Speed dial: sematan dulu (urutan sematan), lalu rekomendasi yang belum tersemat. Duplikat dibuang menurut
 * [radioTrackKey] (versi lagu yang sama dari sumber lain dianggap satu). Daftar dipotong ke [limit], tetapi sematan
 * tidak pernah terpotong.
 */
fun mergeSpeedDial(
    pins: List<Track>,
    recommendations: List<Track>,
    limit: Int = SPEED_DIAL_TILE_LIMIT,
): List<Track> {
    val pinned = enrichSpeedDialPins(pins.distinctBy(::radioTrackKey), recommendations)
    return (pinned + recommendations).distinctBy(::radioTrackKey).take(maxOf(limit, pinned.size))
}

/**
 * Metadata sematan lagu disegarkan dari data terbaru (padanan `enrichSpeedDialPins` Metrolist): bila lagu yang sama
 * (menurut [radioTrackKey]) ada di [fresh] (rekomendasi, dsb.), judul/artis/album/sampul/durasi dari sana dipakai,
 * dan bagian yang kosong di sana diisi dari sematan. Urutan sematan tidak berubah; hanya data yang diperbarui.
 */
fun enrichSpeedDialPins(
    pins: List<Track>,
    fresh: List<Track>,
): List<Track> {
    if (pins.isEmpty() || fresh.isEmpty()) return pins
    val byKey = HashMap<String, Track>()
    for (t in fresh) byKey.putIfAbsent(radioTrackKey(t), t)
    return pins.map { pin ->
        val other = byKey[radioTrackKey(pin)] ?: return@map pin
        // Identitas (id, tautan) tetap milik sematan supaya memutar dan melepas sematan tidak berubah.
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

/** Petak Kejutan tampil bila ada lagu yang bisa dipilih. */
fun shouldShowSurprise(itemCount: Int): Boolean = itemCount > 0

/**
 * Lagu acak untuk "Kejutan". [previous] (kunci [radioTrackKey] hasil sebelumnya) dihindari selama masih ada pilihan
 * lain, supaya ketukan beruntun tidak mengulang lagu yang sama. null bila [items] kosong.
 */
fun pickSurprise(
    items: List<Track>,
    random: Random = Random.Default,
    previous: String? = null,
): Track? {
    if (items.isEmpty()) return null
    val pool = if (previous != null && items.size > 1) items.filter { radioTrackKey(it) != previous }.ifEmpty { items } else items
    return pool[random.nextInt(pool.size)]
}

/** Sasaran petak "Kejutan": satu lagu atau satu tautan (playlist, Koleksi, artis, album). */
sealed interface SurpriseTarget {
    /** Kunci identitas, dipakai supaya ketukan beruntun tidak mengulang hasil yang sama. */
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

/**
 * Pilihan acak "Kejutan" dari SEMUA petak: lagu dan tautan (playlist, Koleksi, artis, album) sama-sama ikut undian,
 * seperti Metrolist (`enabledItems.randomOrNull()`). [previous] ([SurpriseTarget.key] hasil sebelumnya) dihindari
 * selama masih ada pilihan lain. null bila tidak ada petak sama sekali.
 */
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

/** Lagu acak dari isi satu playlist untuk bibit radio (padanan benih acak Metrolist saat Kejutan memilih playlist). */
fun pickSurpriseSeed(
    tracks: List<Track>,
    random: Random = Random.Default,
): Track? {
    val usable = tracks.filter { it.title.isNotBlank() }
    if (usable.isEmpty()) return null
    return usable[random.nextInt(usable.size)]
}

/**
 * Pintu bersama sematan lagu ([SpeedDialPins]) dan tautan ([SpeedDialLinks]): satu kunci dan satu batas
 * [SPEED_DIAL_MAX_PINS] untuk jumlah keduanya. Kedua penyimpan harus memakai [SpeedDialGate] yang sama.
 */
class SpeedDialGate {
    internal val lock = Mutex()
    internal var trackCount: suspend () -> Int = { 0 }
    internal var linkCount: suspend () -> Int = { 0 }
}

/** Penyimpan sematan Speed dial. Satu per proses; aman dipanggil dari beberapa coroutine. */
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

    /** Petak Kejutan disematkan: Speed dial selalu tampil dan Kejutan memilih dari semua lagu Beranda. */
    val surprisePinned: StateFlow<Boolean> get() = surprise

    /** Sematan terkini (urutan sematan); baru terisi setelah [restore]. */
    val pins: StateFlow<List<Track>> get() = state

    suspend fun restore() = lock.withLock { ensureLoaded() }

    suspend fun read(): List<Track> = lock.withLock { ensureLoaded(); state.value }

    fun isPinned(track: Track): Boolean = state.value.any { radioTrackKey(it) == radioTrackKey(track) }

    /** Sematkan bila belum, lepas bila sudah. [PinResult.Full] = lagu + tautan sudah [SPEED_DIAL_MAX_PINS], tidak berubah. */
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
                // Satu batas untuk lagu + tautan (jumlah tautan dibaca di bawah kunci bersama).
                if (current.size + gate.linkCount() >= SPEED_DIAL_MAX_PINS) return@withLock PinResult.Full
                next = current + track
                result = PinResult.Pinned
            }
            state.value = next
            store.set(SPEED_DIAL_KEY, JsonArray(next.map(::trackToJson)).toString())
            result
        }

    /** Pindahkan lagu tersemat ke urutan pertama. false bila lagu itu tidak tersemat atau sudah pertama. */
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

/** Data rusak/bukan larik = kosong; elemen rusak dibuang; duplikat dibuang; dipotong ke [SPEED_DIAL_MAX_PINS]. */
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
