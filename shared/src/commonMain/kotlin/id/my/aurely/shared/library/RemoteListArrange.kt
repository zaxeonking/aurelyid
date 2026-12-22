package id.my.aurely.shared.library

import id.my.aurely.shared.sync.RemotePlaylistRef

enum class RemoteSort { Default, Name, MostSongs }

fun RemoteSort.next(): RemoteSort =
    when (this) {
        RemoteSort.Default -> RemoteSort.Name
        RemoteSort.Name -> RemoteSort.MostSongs
        RemoteSort.MostSongs -> RemoteSort.Default
    }

fun arrangeRemoteRefs(
    refs: List<RemotePlaylistRef>,
    query: String,
    sort: RemoteSort,
    nameOrder: Comparator<String>,
): List<RemotePlaylistRef> {
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) refs else refs.filter { it.name.lowercase().contains(q) }
    return when (sort) {
        RemoteSort.Default -> shown
        RemoteSort.Name -> shown.sortedWith { a, b -> nameOrder.compare(a.name, b.name) }
        RemoteSort.MostSongs -> shown.sortedByDescending { it.trackCount ?: -1 }
    }
}
