package com.musicverse.shared.library

import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.library.LibraryPrefs
import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist

/**
 * Urutan tampil Koleksi (PAR-LIB-01). `Recent` = `savedAt` menurun; `Name` = judul menurut [nameOrder]
 * (locale id, abaikan huruf/aksen; di Android `localTextComparator()`). Pengurutan stabil: seri mengikuti urutan
 * [saved] dari repositori, jadi hasil tidak berkedip saat dua entri berwaktu sama.
 */
fun arrangeCollection(
    saved: List<SavedPlaylist>,
    sort: LibrarySort,
    nameOrder: Comparator<String>,
): List<SavedPlaylist> =
    when (sort) {
        LibrarySort.Recent -> saved.sortedByDescending { it.savedAt }
        LibrarySort.Name -> saved.sortedWith { a, b -> nameOrder.compare(a.playlist.title, b.playlist.title) }
    }

/**
 * Urutan tampil "Playlist saya" (PAR-MYPL-02/05): "Lagu Disukai" paling atas, lalu yang disematkan, lalu sisanya;
 * di dalam tiap kelompok mengikuti urutan [list] dari repositori (yang baru dibuat/dipulihkan di depan, D22-1).
 * Sematan pada "Lagu Disukai" diabaikan. Tidak menambah "Lagu Disukai" bila tidak ada di [list].
 */
fun arrangeUserPlaylists(list: List<UserPlaylist>): List<UserPlaylist> {
    val liked = list.filter { it.id == LIKED_ID }
    val likedPodcasts = list.filter { it.id == LIKED_PODCASTS_ID }
    val rest = list.filter { !isBuiltInPlaylistId(it.id) }
    return liked + likedPodcasts + rest.filter { it.pinned } + rest.filter { !it.pinned }
}

/** Isi halaman Pustaka siap tampil (tiga bagian + tanda kosong; PAR-LIB-01/02). */
data class LibraryContent(
    val collection: List<SavedPlaylist>,
    val recent: List<RecentPlay>,
    val mine: List<UserPlaylist>,
    val prefs: LibraryPrefs,
) {
    val collectionEmpty: Boolean get() = collection.isEmpty()
    val recentEmpty: Boolean get() = recent.isEmpty()

    /** "Playlist saya" kosong bila hanya "Lagu Disukai" yang ada dan ia tak berisi lagu (PAR-LIB-02, D22-2). */
    val mineEmpty: Boolean get() = mine.all { isBuiltInPlaylistId(it.id) && it.tracks.isEmpty() }
}

fun buildLibraryContent(
    saved: List<SavedPlaylist>,
    recent: List<RecentPlay>,
    mine: List<UserPlaylist>,
    prefs: LibraryPrefs,
    nameOrder: Comparator<String>,
): LibraryContent =
    LibraryContent(
        collection = arrangeCollection(saved, prefs.sort, nameOrder),
        recent = recent,
        mine = arrangeUserPlaylists(mine),
        prefs = prefs,
    )
