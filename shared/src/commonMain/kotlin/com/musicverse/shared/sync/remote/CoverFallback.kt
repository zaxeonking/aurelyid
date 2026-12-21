package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.data.remote.ItunesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Satu sumber sampul cadangan: cari berdasarkan judul + artis, hasil null bila tidak ketemu/ragu. */
fun interface CoverLookup {
    suspend fun find(
        title: String,
        artist: String,
    ): String?
}

/**
 * Rantai sampul cadangan: dipakai saat lagu tidak punya sampul atau gambarnya gagal dimuat. Sumber dicoba berurutan
 * (iTunes lalu Deezer, keduanya publik tanpa kunci); hasil (termasuk "tidak ada") di-memo supaya tidak mengetuk API
 * berulang untuk lagu yang sama. Kegagalan jaringan TIDAK di-memo, jadi dicoba lagi nanti.
 */
class CoverFallbackResolver(
    private val sources: List<CoverLookup>,
    private val memoSize: Int = 300,
) {
    private val lock = Mutex()
    private val memo =
        object : LinkedHashMap<String, String?>(memoSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>) = size > memoSize
        }

    suspend fun resolve(
        title: String,
        artist: String,
    ): String? {
        val key = normalizeForMatch(title) + "|" + normalizeForMatch(artist)
        if (key == "|") return null
        lock.withLock { if (memo.containsKey(key)) return memo[key] }
        var failed = false
        var found: String? = null
        for (source in sources) {
            val hit =
                try {
                    source.find(title, artist)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    null
                }
            if (hit != null) {
                found = hit
                break
            }
        }
        if (found != null || !failed) lock.withLock { memo[key] = found }
        return found
    }
}

/** iTunes Search: ambil `artworkUrl100` baris yang judul dan artisnya cocok, lalu naikkan ukurannya. */
class ItunesCoverLookup(
    private val api: ItunesApi,
    private val country: String = "ID",
) : CoverLookup {
    override suspend fun find(
        title: String,
        artist: String,
    ): String? {
        val result = api.searchSongRows("$title $artist", country)
        val rows = (result as? Outcome.Ok)?.value ?: return null
        val row =
            rows.firstOrNull {
                titleMatches(title, it.trackName.orEmpty()) && artistMatches(artist, it.artistName.orEmpty())
            } ?: return null
        return resizeCoverUrl(row.artworkUrl100, CoverSize.Medium)
    }
}

/** Deezer Search: sampul hasil pertama yang judul dan artisnya cocok. */
class DeezerCoverLookup(
    private val api: DeezerApi,
) : CoverLookup {
    override suspend fun find(
        title: String,
        artist: String,
    ): String? {
        val result = api.searchTracks("$title $artist", 5)
        val tracks = (result as? Outcome.Ok)?.value ?: return null
        val track =
            tracks.firstOrNull {
                titleMatches(title, it.title) && artistMatches(artist, it.artistText) && !it.coverUrl.isNullOrBlank()
            } ?: return null
        return resizeCoverUrl(track.coverUrl, CoverSize.Medium)
    }
}

/** Huruf kecil, buang tanda baca dan keterangan dalam kurung (`(feat. X)`, `[Remastered]`). */
internal fun normalizeForMatch(text: String): String =
    text
        .lowercase()
        .replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

internal fun titleMatches(
    wanted: String,
    got: String,
): Boolean {
    val a = normalizeForMatch(wanted)
    val b = normalizeForMatch(got)
    return a.isNotEmpty() && b.isNotEmpty() && (a == b || a.startsWith("$b ") || b.startsWith("$a "))
}

internal fun artistMatches(
    wanted: String,
    got: String,
): Boolean {
    val a = normalizeForMatch(wanted)
    val b = normalizeForMatch(got)
    if (a.isEmpty() || b.isEmpty()) return false
    // Teks artis legacy dipisah koma: cocok bila SALAH SATU nama artis sama/terkandung.
    val names = wanted.split(',', '&').map { normalizeForMatch(it) }.filter { it.isNotEmpty() }
    return names.any { it == b || b.contains(it) || it.contains(b) } || a == b
}
