package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track
import kotlin.concurrent.Volatile

/**
 * Pemisah antrean musik dan podcast. Satu antrean hanya berisi SATU jenis: antrean musik tidak memuat episode
 * podcast, dan antrean podcast tidak memuat lagu. Jenis antrean mengikuti lagu yang dipilih pengguna (yang diputar).
 *
 * Murni dan tanpa I/O. Satu-satunya "ingatan" adalah [PodcastQueueKnowledge] (identitas episode yang idenya sudah
 * berganti setelah diunduh); isinya diisi oleh pemilik pemutar dan kosong di tes.
 */
enum class QueueKind { Music, Podcast }

/**
 * Identitas ([trackIdentity]) episode podcast yang diketahui walau id-nya bukan `ytpod:` lagi (misalnya episode yang
 * sudah diunduh). Diisi `PlaybackHost` dari `UserPlaylistRepository.episodeIdentities()`.
 */
object PodcastQueueKnowledge {
    @Volatile
    var identities: Set<String> = emptySet()
}

/** True bila [this] episode podcast: id `ytpod:`, tautan episode Spotify, atau identitasnya dikenal sebagai episode. */
fun Track.isPodcastForQueue(known: Set<String> = PodcastQueueKnowledge.identities): Boolean =
    isPodcastEpisodeTrack(this) ||
        externalUrl?.contains("open.spotify.com/episode/") == true ||
        (known.isNotEmpty() && trackIdentity(this) in known)

fun Track.queueKind(known: Set<String> = PodcastQueueKnowledge.identities): QueueKind =
    if (isPodcastForQueue(known)) QueueKind.Podcast else QueueKind.Music

/** Hasil [sameKindQueue]: antrean yang sudah disaring dan indeks lagu terpilih di dalamnya. */
data class FilteredQueue(
    val queue: List<Track>,
    val index: Int,
)

/**
 * Menyaring [queue] supaya hanya memuat jenis yang sama dengan `queue[index]`, urutan asli tetap. Lagu terpilih selalu
 * ikut (jenisnya sendiri), jadi hasilnya tidak pernah kosong. Indeks tidak sah mengembalikan masukan apa adanya.
 */
fun sameKindQueue(
    queue: List<Track>,
    index: Int,
    known: Set<String> = PodcastQueueKnowledge.identities,
): FilteredQueue {
    if (index !in queue.indices) return FilteredQueue(queue, index)
    val kind = queue[index].queueKind(known)
    if (queue.all { it.queueKind(known) == kind }) return FilteredQueue(queue, index)
    val kept = ArrayList<Track>(queue.size)
    var newIndex = 0
    for ((i, t) in queue.withIndex()) {
        if (i == index) newIndex = kept.size
        if (i == index || t.queueKind(known) == kind) kept += t
    }
    return FilteredQueue(kept, newIndex)
}
