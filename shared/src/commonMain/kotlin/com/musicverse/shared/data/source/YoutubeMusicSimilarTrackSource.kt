package com.musicverse.shared.data.source

import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.sync.remote.YoutubeMusicLinkApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * "Lagu mirip" dari radio YouTube Music (padanan data "related" Metrolist): cari `videoId` lagu benih, lalu ambil antrean
 * radionya. Tidak ada hasil/gagal = [fallback] (radio artis Deezer) supaya Beranda tetap terisi. `videoId` yang sudah
 * ditemukan diingat selama proses berjalan agar benih yang sama tidak dicari ulang.
 *
 * **[?]** Belum diuji terhadap respons langsung YouTube Music; hanya JSON sintetis.
 */
class YoutubeMusicSimilarTrackSource(
    private val api: YoutubeMusicLinkApi,
    private val fallback: SimilarTrackSource? = null,
) : SimilarTrackSource {
    private val lock = Mutex()
    private val ids = HashMap<String, String?>()

    override suspend fun similarTo(seed: Track): List<Track> {
        val related =
            try {
                val id = videoIdOf(seed)
                if (id == null) emptyList() else api.relatedTo(id)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList()
            }
        return related.ifEmpty { fallback?.similarTo(seed).orEmpty() }
    }

    private suspend fun videoIdOf(seed: Track): String? {
        if (seed.id.value.startsWith("ytm-")) return seed.id.value.removePrefix("ytm-")
        val key = radioTrackKey(seed)
        lock.withLock { if (ids.containsKey(key)) return ids[key] }
        val query = "${seed.title} ${seed.artistText.substringBefore(',')}".trim()
        val found = api.findSongId(query)
        lock.withLock { ids[key] = found }
        return found
    }
}
