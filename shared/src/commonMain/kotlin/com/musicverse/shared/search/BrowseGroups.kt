package com.musicverse.shared.search

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.splitArtists

/** Tab halaman "Artis & Album" (legacy `BrowsePage`, `?tab=`; bawaan Artis). */
enum class BrowseTab(
    val key: String,
) {
    Artist("artist"),
    Album("album"),
    ;

    companion object {
        /** `params.get('tab') === 'album' ? 'album' : 'artist'`. */
        fun fromKey(key: String?): BrowseTab = if (key == Album.key) Album else Artist
    }
}

/** Satu artis atau satu album beserta lagu yang ada di perangkat. */
data class BrowseGroup(
    val name: String,
    val tracks: List<Track>,
)

/**
 * Urutan nama bawaan untuk `localeCompare(..., 'id')` legacy: tanpa huruf besar/kecil dan aksen dulu, lalu aksen, lalu huruf kecil sebelum besar.
 * Hanya pendekatan: `androidApp` memberi pembanding ICU (`Collator` bahasa Indonesia) yang sebenarnya.
 */
val DefaultNameOrder: Comparator<String> =
    Comparator { a, b ->
        val primary = normalizeSearchText(a).compareTo(normalizeSearchText(b))
        if (primary != 0) return@Comparator primary
        // Seri ICU: yang tanpa aksen dulu, lalu huruf kecil sebelum huruf besar.
        val accent = a.lowercase().compareTo(b.lowercase())
        if (accent != 0) accent else b.compareTo(a)
    }

private fun norm(value: String): String = value.trimJs().lowercase()

/**
 * Lagu di perangkat untuk "Artis & Album" (legacy `all`): Koleksi, lalu Playlist saya, lalu riwayat putar; satu lagu
 * satu kali menurut [recentKey], kemunculan pertama menang.
 */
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

/**
 * Kelompokkan per artis (satu lagu masuk ke SETIAP artisnya) atau per album (album kosong dilewati). Kunci kelompok =
 * nama dipangkas + huruf kecil; nama tampil = ejaan KEMUNCULAN PERTAMA. Urutan: lagu terbanyak dulu, lalu nama.
 */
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

/** Kelompok yang dipilih lewat `?g=` (nama dibandingkan tanpa beda huruf); null bila tidak ada. */
fun activeBrowseGroup(
    groups: List<BrowseGroup>,
    selected: String?,
): BrowseGroup? = selected?.takeIf { it.isNotEmpty() }?.let { s -> groups.firstOrNull { norm(it.name) == norm(s) } }

/** Saring daftar kelompok menurut nama (`includes` pada nama yang sudah dipangkas + huruf kecil). */
fun filterBrowseGroups(
    groups: List<BrowseGroup>,
    query: String,
): List<BrowseGroup> {
    val q = norm(query)
    return if (q.isEmpty()) groups else groups.filter { norm(it.name).contains(q) }
}
