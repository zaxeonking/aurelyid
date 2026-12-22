package id.my.aurely.shared.library

import id.my.aurely.shared.domain.library.LibrarySort
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylistSummary

sealed interface LibraryEntry {
    val key: String
    val title: String

    val at: Long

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

fun List<LibraryEntry>.selectable(): List<LibraryEntry> = filter { !it.locked }

data class LibraryEntryCounts(
    val total: Int,
    val mine: Int,
)

fun libraryEntryCounts(
    entries: List<LibraryEntry>,
    mine: List<UserPlaylistSummary>,
): LibraryEntryCounts = LibraryEntryCounts(entries.size, mine.size)
