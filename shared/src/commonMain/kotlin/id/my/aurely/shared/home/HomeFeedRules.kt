package id.my.aurely.shared.home

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.Track

const val DAY_MS = 86_400_000L

const val MAX_FAV_PLAYLISTS = 10

private const val REPLAY_MIN_PLAYS = 2
private const val REPLAY_MIN_IDLE_DAYS = 2
private const val MAX_REPLAY = 15

fun sameArtist(
    a: String,
    b: String,
): Boolean {
    val x = normalizeSearchText(a)
    val y = normalizeSearchText(b)
    return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
}

fun hashOf(value: String): Long {
    var h = 0L
    for (ch in value) h = (h * 31 + ch.code) and 0xFFFFFFFFL
    return h
}

data class FavPlaylist(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val plays: Int,
    val last: Long,
    val mineId: String? = null,
    val savedUrl: String? = null,
)

private class PlaylistGroup(
    var count: Int = 0,
    var last: Long = 0,
    var cover: String? = null,
)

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

data class FavArtist(
    val name: String,
    val plays: Int,
    val hit: Artist?,
    val podcast: Boolean = false,
    val cover: String? = null,
)

data class RecSection(
    val id: String,
    val title: String,
    val subtitle: String?,
    val tracks: List<Track>,
)

const val CHART_SECTION_ID = "chart"
