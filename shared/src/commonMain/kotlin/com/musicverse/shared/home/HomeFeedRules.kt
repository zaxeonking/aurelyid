package com.musicverse.shared.home

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track

/**
 * Aturan murni komposisi Beranda (legacy `hooks/useHomeFeed.ts`): playlist/artis favorit dan "Dengar lagi".
 * Tanpa jaringan dan tanpa waktu sistem (waktu diberikan pemanggil) supaya bisa dites. Pengumpulan data
 * (resolusi artis, radio artis) ada di pelari terpisah.
 */
const val DAY_MS = 86_400_000L

/** Maks. playlist favorit (legacy `.slice(0, 10)`). */
const val MAX_FAV_PLAYLISTS = 10

private const val REPLAY_MIN_PLAYS = 2
private const val REPLAY_MIN_IDLE_DAYS = 2
private const val MAX_REPLAY = 15

/**
 * Padanan `sameArtist`: nama dinormalkan ([normalizeSearchText]); cocok bila sama atau yang satu memuat yang lain;
 * nama kosong (setelah normalisasi) tidak pernah cocok.
 */
fun sameArtist(
    a: String,
    b: String,
): Boolean {
    val x = normalizeSearchText(a)
    val y = normalizeSearchText(b)
    return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
}

/** Padanan `hashOf`: `h = (h * 31 + charCodeAt) >>> 0` (32 bit tak bertanda, unit UTF-16). */
fun hashOf(value: String): Long {
    var h = 0L
    for (ch in value) h = (h * 31 + ch.code) and 0xFFFFFFFFL
    return h
}

/** Playlist yang sering didengar (legacy `FavPlaylist`). Tepat satu dari [mineId] / [savedUrl] terisi. */
data class FavPlaylist(
    val id: String,
    val title: String,
    val coverUrl: String?,
    /** Jumlah lagu berbeda yang diputar dari playlist ini. */
    val plays: Int,
    val last: Long,
    /** Playlist saya (buka halamannya). */
    val mineId: String? = null,
    /** Playlist Koleksi (muat lewat URL). */
    val savedUrl: String? = null,
)

private class PlaylistGroup(
    var count: Int = 0,
    var last: Long = 0,
    var cover: String? = null,
)

/**
 * Padanan `useFavoritePlaylists`: kelompokkan "Baru diputar" menurut `playlistId`; tiap kelompok dicocokkan ke
 * Playlist saya (`id` atau `sourceId` sama) lebih dulu, baru Koleksi (id sama dan bukan hasil cari). Kelompok yang
 * tidak cocok dibuang; satu playlist tidak muncul dua kali. Urut: banyak diputar, lalu terbaru; maks. 10.
 */
fun favoritePlaylists(
    recent: List<RecentPlay>,
    saved: List<SavedPlaylist>,
    mine: List<UserPlaylist>,
): List<FavPlaylist> {
    val groups = LinkedHashMap<String, PlaylistGroup>()
    for (entry in recent) {
        val id = entry.playlistId
        if (id.isNullOrEmpty()) continue
        val group = groups.getOrPut(id) { PlaylistGroup() }
        group.count += 1
        group.last = maxOf(group.last, entry.playedAt)
        if (group.cover.isNullOrEmpty()) group.cover = entry.track.coverUrl
    }
    val out = ArrayList<FavPlaylist>()
    val used = HashSet<String>()
    for ((id, group) in groups) {
        val own = mine.firstOrNull { it.id == id || it.sourceId == id }
        if (own != null) {
            if (!used.add("m:${own.id}")) continue
            out +=
                FavPlaylist(
                    id,
                    own.name,
                    own.tracks.firstOrNull()?.coverUrl ?: group.cover,
                    group.count,
                    group.last,
                    mineId = own.id,
                )
            continue
        }
        val keep = saved.firstOrNull { it.playlist.id == id && it.playlist.kind != PlaylistKind.SearchResult }
        if (keep != null) {
            if (!used.add("s:${keep.playlist.id}")) continue
            out +=
                FavPlaylist(
                    id,
                    keep.playlist.title,
                    keep.playlist.coverUrl?.takeIf { it.isNotEmpty() } ?: group.cover,
                    group.count,
                    group.last,
                    savedUrl = keep.playlist.url,
                )
        }
    }
    return out
        .sortedWith(compareByDescending<FavPlaylist> { it.plays }.thenByDescending { it.last })
        .take(MAX_FAV_PLAYLISTS)
}

/**
 * Padanan `replay` ("Dengar lagi"): lagu yang diputar >= 2 kali tetapi terakhir > 2 hari lalu, paling sering dulu,
 * lalu terbaru; maks. 15. Kunci lagu = [recentKey]; lagu yang dipakai = kemunculan PERTAMA di log.
 */
fun replayCandidates(
    log: List<PlayLogEntry>,
    nowMs: Long,
): List<Track> {
    class Group(
        val track: Track,
        var count: Int,
        var last: Long,
    )
    val map = LinkedHashMap<String, Group>()
    for (entry in log) {
        val key = recentKey(entry.track)
        val hit = map[key]
        if (hit != null) {
            hit.count += 1
            hit.last = maxOf(hit.last, entry.at)
        } else {
            map[key] = Group(entry.track, 1, entry.at)
        }
    }
    val cutoff = nowMs - REPLAY_MIN_IDLE_DAYS * DAY_MS
    return map.values
        .filter { it.count >= REPLAY_MIN_PLAYS && it.last < cutoff }
        .sortedWith(compareByDescending<Group> { it.count }.thenByDescending { it.last })
        .take(MAX_REPLAY)
        .map { it.track }
}

/**
 * Artis dari lagu yang sering didengar; [hit] null selama belum ditemukan atau tidak cocok (kartu lalu mencari lewat
 * nama).
 */
data class FavArtist(
    val name: String,
    val plays: Int,
    val hit: Artist?,
    /** True bila yang diputar dari nama ini episode podcast: dibuka sebagai acara podcast, bukan artis Deezer. */
    val podcast: Boolean = false,
    /** Sampul cadangan (sampul episode terbaru di log putar) saat [hit] tak punya foto, mis. podcast. */
    val cover: String? = null,
)

/** Satu bagian rekomendasi (legacy `RecSection`). */
data class RecSection(
    val id: String,
    val title: String,
    val subtitle: String?,
    val tracks: List<Track>,
)

/** Id bagian rekomendasi cadangan (chart dunia) untuk pengguna tanpa riwayat. */
const val CHART_SECTION_ID = "chart"
