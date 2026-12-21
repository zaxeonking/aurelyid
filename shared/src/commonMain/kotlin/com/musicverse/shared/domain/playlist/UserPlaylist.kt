package com.musicverse.shared.domain.playlist

import com.musicverse.shared.core.text.isJsWhitespace
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX

/** Batas dan konstanta "Playlist saya" (legacy `myPlaylistStorage.ts`, `05` §3.3). */
const val MAX_USER_PLAYLISTS = 100
const val MAX_USER_PLAYLIST_TRACKS = 1000
const val MAX_USER_PLAYLIST_NAME = 60

/** Semua ID playlist buatan pengguna diawali ini; data tersimpan tanpa awalan ini dibuang. */
const val USER_PLAYLIST_ID_PREFIX = "my-"

/** Playlist bawaan "Lagu Disukai" (tombol hati): ID tetap, tidak bisa dihapus atau diganti namanya (keputusan O4). */
const val LIKED_ID = "my-liked"
const val LIKED_NAME = "Liked Songs"

fun isLikedId(id: String): Boolean = id == LIKED_ID

/**
 * Playlist bawaan kedua "Liked Podcasts": tujuan tombol hati di pemutar penuh untuk EPISODE podcast (id `ytpod:`).
 * Sama seperti [LIKED_ID]: ID tetap, tidak bisa dihapus, diganti namanya, atau disematkan; selalu ada (dibuat virtual
 * bila belum tersimpan). Bedanya: ia tampil di halaman Podcasts (bukan daftar Playlist di Pustaka).
 */
const val LIKED_PODCASTS_ID = "my-liked-podcasts"
const val LIKED_PODCASTS_NAME = "Liked Podcasts"

fun isLikedPodcastsId(id: String): Boolean = id == LIKED_PODCASTS_ID

/** Playlist bawaan yang dilindungi: "Liked Songs" dan "Liked Podcasts". */
fun isBuiltInPlaylistId(id: String): Boolean = id == LIKED_ID || id == LIKED_PODCASTS_ID

/** Playlist "disukai" (sumber status hati): sama dengan [isBuiltInPlaylistId]; nama ini dipakai di tempat yang bicara soal hati. */
fun isLikedPlaylistId(id: String): Boolean = isBuiltInPlaylistId(id)

/** Episode podcast hasil cari/putar (`ytpod:<videoId>`), dikenali dari id lagunya. */
fun isPodcastEpisodeTrack(track: Track): Boolean = track.id.value.startsWith(PODCAST_TRACK_PREFIX)

/**
 * Daftar identitas ([trackIdentity]) episode podcast yang pernah terlihat berid `ytpod:` (saat disukai atau diantre
 * unduh). Perlu karena setelah diunduh id lagunya berganti jadi kunci unduhan dan awalan `ytpod:` hilang. Awalan `mv2:` =
 * penanda internal (tidak ikut cadangan).
 */
const val PODCAST_EPISODES_KEY = "mv2:podcastEpisodes:v1"

/** Batas daftar [PODCAST_EPISODES_KEY]; yang paling lama dibuang. */
const val MAX_PODCAST_EPISODE_MARKS = 3000

/** Tujuan hati berdasarkan id saja: `ytpod:` ke [LIKED_PODCASTS_ID], selain itu [LIKED_ID]. Repositori juga mengenali episode terunduh (lihat `toggleLike`). */
fun likedIdFor(track: Track): String = if (isPodcastEpisodeTrack(track)) LIKED_PODCASTS_ID else LIKED_ID

/**
 * Playlist buatan pengguna di perangkat (legacy `MyPlaylist`; kontrak `05` §3.3).
 * [createdAt] dan [updatedAt] = epoch ms; 0 bila data lama tak punya waktu.
 * Setiap lagu di [tracks] memakai ID unik di dalam playlist ini (bukan ID Spotify).
 */
data class UserPlaylist(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val tracks: List<Track>,
    /** ID playlist Spotify asal bila dibuat otomatis oleh "Unduh semua"; null bila tidak. */
    val sourceId: String? = null,
    /** Disematkan: tampil tepat di bawah "Lagu Disukai". Tidak pernah true untuk [LIKED_ID]. */
    val pinned: Boolean = false,
)

/**
 * Padanan `cleanPlaylistName`: rangkaian spasi jadi satu spasi, dipangkas, dipotong ke 60 unit UTF-16
 * (seperti `slice` JS), dipangkas lagi. Null bila hasilnya kosong.
 */
fun cleanPlaylistName(raw: String): String? {
    val collapsed = StringBuilder(raw.length)
    var pendingSpace = false
    for (c in raw) {
        if (c.isJsWhitespace()) {
            pendingSpace = true
        } else {
            if (pendingSpace && collapsed.isNotEmpty()) collapsed.append(' ')
            collapsed.append(c)
            pendingSpace = false
        }
    }
    val name = collapsed.toString().take(MAX_USER_PLAYLIST_NAME).trimEnd { it.isJsWhitespace() }
    return name.ifEmpty { null }
}

/**
 * Padanan `ensureLiked`: "Lagu Disukai" selalu ada dan selalu di urutan pertama; namanya dipaksa baku.
 * Bila ID-nya muncul lebih dari sekali, yang pertama dipakai dan sisanya dibuang. [nowMs] dipakai hanya bila
 * playlist harus dibuat baru (kosong).
 */
fun ensureLiked(
    list: List<UserPlaylist>,
    nowMs: Long,
): List<UserPlaylist> {
    val liked = list.firstOrNull { it.id == LIKED_ID }
    val rest = list.filter { it.id != LIKED_ID }
    val head =
        liked?.copy(name = LIKED_NAME)
            ?: UserPlaylist(LIKED_ID, LIKED_NAME, createdAt = nowMs, updatedAt = nowMs, tracks = emptyList())
    return listOf(head) + rest
}

/**
 * Padanan `trackIdentity`: kunci "lagu yang sama" di dalam satu playlist (satu dari empat definisi, keputusan O2):
 * ID lagu Spotify bila URL-nya tautan lagu Spotify, selain itu URL apa adanya. Lagu tanpa URL memakai ID-nya.
 */
fun trackIdentity(track: Track): String = trackIdentity(track.id.value, track.externalUrl)

/** Sama dengan [trackIdentity] untuk lagu, tetapi dari kolom mentah (dipakai penggabungan impor dari basis data). */
fun trackIdentity(
    trackId: String,
    externalUrl: String?,
): String {
    val url = externalUrl ?: return trackId
    return extractSpotifyTrackId(url) ?: url
}

/**
 * Seperti [ensureLiked] untuk "Liked Podcasts": selalu ada, namanya dipaksa baku, id kembar dibuang (yang pertama dipakai).
 * Tidak memindahkan urutan: bila sudah ada tetap di tempatnya; bila belum, dibuat kosong dan ditaruh tepat setelah
 * "Liked Songs" (urutan pertama bila "Liked Songs" tidak ada di [list]).
 */
fun ensureLikedPodcasts(
    list: List<UserPlaylist>,
    nowMs: Long,
): List<UserPlaylist> {
    val first = list.indexOfFirst { it.id == LIKED_PODCASTS_ID }
    if (first >= 0) {
        val renamed = list[first].copy(name = LIKED_PODCASTS_NAME, pinned = false)
        return list.filterIndexed { i, p -> p.id != LIKED_PODCASTS_ID || i == first }.map { if (it.id == LIKED_PODCASTS_ID) renamed else it }
    }
    val fresh = UserPlaylist(LIKED_PODCASTS_ID, LIKED_PODCASTS_NAME, createdAt = nowMs, updatedAt = nowMs, tracks = emptyList())
    val at = if (list.firstOrNull()?.id == LIKED_ID) 1 else 0
    return list.take(at) + fresh + list.drop(at)
}

/** Ringkasan ringan satu playlist (tanpa memuat lagunya): untuk daftar/kartu. Isi lagu lewat `playlistTracks(id)`. */
data class UserPlaylistSummary(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceId: String? = null,
    val pinned: Boolean = false,
    val trackCount: Int,
    /** Sampul lagu-lagu pertama (maks. 4) untuk mosaik. */
    val covers: List<String> = emptyList(),
)

fun UserPlaylist.toSummary(): UserPlaylistSummary =
    UserPlaylistSummary(
        id, name, createdAt, updatedAt, sourceId, pinned, tracks.size,
        tracks.asSequence().mapNotNull { it.coverUrl }.take(4).toList(),
    )

/** Gabungkan ringkasan dengan isi lagunya (dimuat terpisah lewat `playlistTracks`) untuk operasi yang butuh [UserPlaylist]. */
fun UserPlaylistSummary.withTracks(tracks: List<Track>): UserPlaylist =
    UserPlaylist(id, name, createdAt, updatedAt, tracks, sourceId, pinned)
