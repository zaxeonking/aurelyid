package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.splitArtists

enum class BrowseTab(
    val key: String,
) {
    Artist("artist"),
    Album("album"),
    ;

    companion object {
        fun fromKey(key: String?): BrowseTab = if (key == Album.key) Album else Artist
    }
}

data class BrowseGroup(
    val name: String,
    val tracks: List<Track>,
)

val DefaultNameOrder: Comparator<String> =
    Comparator { a, b ->
        val primary = normalizeSearchText(a).compareTo(normalizeSearchText(b))
        if (primary != 0) return@Comparator primary
        val accent = a.lowercase().compareTo(b.lowercase())
        if (accent != 0) accent else b.compareTo(a)
    }

private fun norm(value: String): String = value.trimJs().lowercase()

fun collectBrowseTracks(
    saved: List<List<Track>>,
    mine: List<List<Track>>,
    playLog: List<Track>,
): List<Track> {
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    fun add(track: Track) {
        if (seen.add(recentKey(track))) out += track
    }
    saved.forEach { it.forEach(::add) }
    mine.forEach { it.forEach(::add) }
    playLog.forEach(::add)
    return out
}

fun groupBrowse(
    tracks: List<Track>,
    tab: BrowseTab,
    nameOrder: Comparator<String> = DefaultNameOrder,
): List<BrowseGroup> {
    val map = LinkedHashMap<String, Pair<String, ArrayList<Track>>>()
    for (track in tracks) {
        val names =
            when (tab) {
                BrowseTab.Artist -> splitArtists(track.artistText)
                BrowseTab.Album -> track.album.trimJs().takeIf { it.isNotEmpty() }?.let { listOf(it) }.orEmpty()
            }
        for (name in names) {
            val key = norm(name)
            val hit = map[key]
            if (hit != null) hit.second += track else map[key] = name to arrayListOf(track)
        }
    }
    return map.values
        .map { (name, list) -> BrowseGroup(name, list) }
        .sortedWith(compareByDescending<BrowseGroup> { it.tracks.size }.thenComparator { a, b -> nameOrder.compare(a.name, b.name) })
}

fun activeBrowseGroup(
    groups: List<BrowseGroup>,
    selected: String?,
): BrowseGroup? = selected?.takeIf { it.isNotEmpty() }?.let { s -> groups.firstOrNull { norm(it.name) == norm(s) } }

fun filterBrowseGroups(
    groups: List<BrowseGroup>,
    query: String,
): List<BrowseGroup> {
    val q = norm(query)
    return if (q.isEmpty()) groups else groups.filter { norm(it.name).contains(q) }
}
