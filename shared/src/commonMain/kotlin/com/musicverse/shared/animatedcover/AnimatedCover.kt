package com.musicverse.shared.animatedcover

import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Beri sumber per lagu waktu ini sebelum sampul album ikut dicari paralel (ms). */
private const val ALBUM_HEAD_START_MS = 2_500L

/** Rantai sumber per lagu paling lama ini; lewat itu dilepas (tidak di-memo) dan sampul album dipakai. */
private const val TRACK_CHAIN_MAX_MS = 9_000L

/**
 * Sampul bergerak (video HLS/MP4 yang diputar berulang tanpa suara). Apple = persegi 1:1; Spotify Canvas = tegak 9:16
 * (pemutar memangkas tengah supaya mengisi kotak sampul persegi).
 */
data class AnimatedCover(
    val videoUrl: String,
    /** Sumber: `apple` atau `spotify`. Dipakai untuk log/diagnosis, bukan UI. */
    val source: String,
    /** Tautan cadangan (mis. MP4 polos bila HLS gagal); pemutar mencobanya setelah [videoUrl] galat. null = tanpa cadangan. */
    val fallbackUrl: String? = null,
)

/** Satu sumber sampul bergerak. null = lagu/album ini tidak punya (atau tidak yakin cocok). */
fun interface AnimatedCoverSource {
    suspend fun find(
        title: String,
        artist: String,
        album: String,
    ): AnimatedCover?
}

/**
 * Sumber sampul bergerak PER LAGU (mis. Spotify Canvas: tiap lagu punya klip sendiri, bukan per album). [spotifyUrl]
 * = tautan lagu Spotify bila lagunya berasal dari sana (menghindari pencarian ulang); null = belum diketahui.
 */
fun interface TrackCoverSource {
    suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): AnimatedCover?
}

/**
 * Pencari sampul bergerak (padanan `AnimatedArtworkRepository` Auralys): mencoba sumber berurutan, memo hasil
 * "ada" selama proses hidup dan hasil "tidak ada" selama [missTtlMs] (album tanpa sampul bergerak tidak ditanyakan
 * ulang tiap lagu diputar). Kegagalan jaringan/pengecualian TIDAK di-memo supaya dicoba lagi.
 */
class AnimatedCoverRepository(
    private val sources: List<AnimatedCoverSource>,
    private val clock: Clock,
    private val missTtlMs: Long = 6L * 60 * 60 * 1000,
    private val memoSize: Int = 200,
    /** Dicoba LEBIH DULU (klip per lagu lebih spesifik daripada sampul per album); kosong = hanya [sources]. */
    private val trackSources: List<TrackCoverSource> = emptyList(),
    /** Jejak diagnosis (Logcat): sumber mana menjawab apa. Tanpa ini, "tidak muncul" tidak bisa dibedakan dari "tidak ada". */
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
            // Sampul album (Apple) dimulai paralel setelah [ALBUM_HEAD_START_MS] bila sumber per lagu (Canvas Spotify, yang
            // bisa lambat/mati) belum menjawab: sampul album tidak lagi menunggu rantai Canvas yang panjang. Klip per lagu
            // tetap diutamakan bila ada; bila sumber per lagu menjawab lebih dulu, sampul album dibatalkan sebelum dimulai.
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

    /** Memo + coba sumber berurutan (indeks 0 until [count]); kegagalan/pengecualian tidak di-memo. */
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

    /** Klip per lagu: artis + judul (album tidak ikut: lagu berbeda satu album punya klip berbeda). */
    private fun trackKeyOf(
        title: String,
        artist: String,
    ): String? {
        val t = title.trim().lowercase()
        val who = artist.trim().lowercase()
        return if (t.isEmpty() || who.isEmpty()) null else "t|$who|$t"
    }

    /** Album + artis menentukan sampul bergerak (bukan judul lagu): lagu satu album berbagi hasil. */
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
