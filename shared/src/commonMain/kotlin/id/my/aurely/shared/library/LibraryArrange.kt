package id.my.aurely.shared.library

import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.library.LibrarySort
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.LIKED_PODCASTS_ID
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist

fun arrangeCollection(
    saved: List<SavedPlaylist>,
    sort: LibrarySort,
    nameOrder: Comparator<String>,
): List<SavedPlaylist> =
    when (sort) {
        LibrarySort.Recent -> saved.sortedByDescending { it.savedAt }
        LibrarySort.Name -> saved.sortedWith { a, b -> nameOrder.compare(a.playlist.title, b.playlist.title) }
    }

fun arrangeUserPlaylists(list: List<UserPlaylist>): List<UserPlaylist> {
    val liked = list.filter { it.id == LIKED_ID }
    val likedPodcasts = list.filter { it.id == LIKED_PODCASTS_ID }
    val rest = list.filter { !isBuiltInPlaylistId(it.id) }
    return liked + likedPodcasts + rest.filter { it.pinned } + rest.filter { !it.pinned }
}

data class LibraryContent(
    val collection: List<SavedPlaylist>,
    val recent: List<RecentPlay>,
    val mine: List<UserPlaylist>,
    val prefs: LibraryPrefs,
) {
    val collectionEmpty: Boolean get() = collection.isEmpty()
    val recentEmpty: Boolean get() = recent.isEmpty()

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
