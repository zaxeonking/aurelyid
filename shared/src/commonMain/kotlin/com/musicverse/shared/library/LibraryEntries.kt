package com.musicverse.shared.library

import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylistSummary

/**
 * Satu entri daftar "Playlist" gabungan di Pustaka (legacy `PlaylistsSection`, `Entry`): playlist buatan sendiri
 * ([Mine]) dan playlist Spotify yang pernah dimuat ([Saved]). [key] diawali `m:`/`s:` karena ID keduanya bisa
 * kebetulan sama; dipakai sebagai kunci pilihan dan kunci item daftar.
 */
sealed interface LibraryEntry {
    val key: String
    val title: String

    /** Waktu pengurutan "Terbaru": `updatedAt` (Mine) atau `savedAt` (Saved), epoch ms. */
    val at: Long

    /** "Lagu Disukai" tidak bisa dipilih, dihapus, atau diganti namanya. */
    val locked: Boolean get() = false

    data class Mine(
        val playlist: UserPlaylistSummary,
    ) : LibraryEntry {
        override val key: String get() = "m:${playlist.id}"
        override val title: String get() = playlist.name
        override val at: Long get() = playlist.updatedAt
        override val locked: Boolean get() = isBuiltInPlaylistId(playlist.id)
    }

    data class Saved(
        val saved: SavedPlaylist,
    ) : LibraryEntry {
        override val key: String get() = "s:${saved.playlist.id}"
        override val title: String get() = saved.playlist.title
        override val at: Long get() = saved.savedAt
    }
}

/**
 * Daftar gabungan menurut legacy `PlaylistsSection`: playlist Spotify yang sudah menjadi playlist buatan lewat
 * "Unduh semua" (`sourceId` = ID Spotify-nya) hanya tampil sekali, sebagai playlist buatan. Urutan tetap:
 * "Lagu Disukai", lalu yang disematkan, lalu sisanya (termasuk semua Saved) menurut [sort] (`Recent` = [LibraryEntry.at]
 * menurun, `Name` = [nameOrder]). Pengurutan stabil: seri mengikuti urutan masuk (Mine lebih dulu, lalu Saved).
 * Sematan pada "Lagu Disukai" diabaikan.
 *
 * Catatan: "Playlist saya" kini diurutkan menurut `updatedAt` (legacy `byRecent`), bukan urutan buat/pulih repositori
 * seperti [arrangeUserPlaylists] (D22-1); hanya daftar gabungan yang memakai aturan ini.
 */
fun arrangeLibraryEntries(
    mine: List<UserPlaylistSummary>,
    saved: List<SavedPlaylist>,
    sort: LibrarySort,
    nameOrder: Comparator<String>,
): List<LibraryEntry> {
    val converted = mine.mapNotNullTo(HashSet()) { it.sourceId }
    val all: List<LibraryEntry> =
        mine.map { LibraryEntry.Mine(it) } +
            saved.filter { it.playlist.id !in converted }.map { LibraryEntry.Saved(it) }
    fun rank(entry: LibraryEntry): Int =
        when {
            entry is LibraryEntry.Mine && entry.locked -> 0
            entry is LibraryEntry.Mine && entry.playlist.pinned -> 1
            else -> 2
        }
    val within: Comparator<LibraryEntry> =
        when (sort) {
            LibrarySort.Recent -> Comparator { a, b -> b.at.compareTo(a.at) }
            LibrarySort.Name -> Comparator { a, b -> nameOrder.compare(a.title, b.title) }
        }
    val ordering =
        Comparator<LibraryEntry> { a, b ->
            val byRank = rank(a).compareTo(rank(b))
            if (byRank != 0) byRank else within.compare(a, b)
        }
    return all.sortedWith(ordering)
}

/** Entri yang boleh dipilih (semua kecuali "Lagu Disukai"). */
fun List<LibraryEntry>.selectable(): List<LibraryEntry> = filter { !it.locked }

/** Judul kecil bagian: "N playlist · M buatanmu" (M = semua buatan, termasuk Lagu Disukai) atau teks kosong. */
data class LibraryEntryCounts(
    val total: Int,
    val mine: Int,
)

fun libraryEntryCounts(
    entries: List<LibraryEntry>,
    mine: List<UserPlaylistSummary>,
): LibraryEntryCounts = LibraryEntryCounts(entries.size, mine.size)
