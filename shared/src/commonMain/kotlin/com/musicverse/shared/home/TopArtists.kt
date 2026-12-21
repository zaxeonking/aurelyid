package com.musicverse.shared.home

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX

/** Maks. artis favorit yang dicari fotonya di Beranda (legacy `computeStats(log, 10)`). */
const val HOME_TOP_ARTISTS = 10

/** Artis yang sering didengar dan jumlah putarannya. */
data class TopArtist(
    val name: String,
    val count: Int,
)

/** Padanan `splitArtists` (`utils/playLog.ts`): dipisah koma, dipangkas (spasi JS), yang kosong dibuang. */
fun splitArtists(artists: String): List<String> = artists.split(',').map { it.trimJs() }.filter { it.isNotEmpty() }

/**
 * Bagian `topArtists` dari `computeStats` legacy: hitung putaran per nama artis (satu lagu bisa menyumbang ke
 * beberapa artis), urut terbanyak dulu; yang sama banyak tetap menurut kemunculan PERTAMA di log (urutan sisipan
 * `Map` JS + sortir stabil; `sortedByDescending` Kotlin juga stabil). Statistik lengkap (`topTracks`, `total`,
 * `unique`) adalah pekerjaan Fase 22 dan akan memakai fungsi ini.
 */
fun topArtistsOf(
    log: List<PlayLogEntry>,
    top: Int = HOME_TOP_ARTISTS,
): List<TopArtist> {
    val counts = LinkedHashMap<String, Int>()
    for (entry in log) {
        for (name in splitArtists(entry.track.artistText)) counts[name] = (counts[name] ?: 0) + 1
    }
    return counts.entries
        .map { TopArtist(it.key, it.value) }
        .sortedByDescending { it.count }
        .take(top)
}

/**
 * Nama "artis" di log putar yang sebenarnya acara podcast: ada episodenya (id `ytpod:` atau identitas yang tercatat
 * sebagai episode, mis. episode terunduh / yang sudah masuk playlist). Nilai = sampul episode terbaru yang punya
 * gambar (null bila tak ada), dipakai sebagai foto karena podcast tak punya foto artis.
 */
fun podcastArtistsOf(
    log: List<PlayLogEntry>,
    episodeIdentities: Set<String>,
): Map<String, String?> {
    val out = LinkedHashMap<String, String?>()
    for (entry in log.sortedByDescending { it.at }) {
        val track = entry.track
        val episode = track.id.value.startsWith(PODCAST_TRACK_PREFIX) || trackIdentity(track) in episodeIdentities
        if (!episode) continue
        val cover = track.coverUrl?.takeIf { it.isNotBlank() }
        for (name in splitArtists(track.artistText)) {
            if (!out.containsKey(name) || (out[name] == null && cover != null)) out[name] = cover
        }
    }
    return out
}
