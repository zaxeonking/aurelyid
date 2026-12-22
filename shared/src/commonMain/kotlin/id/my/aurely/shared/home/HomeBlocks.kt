package id.my.aurely.shared.home

import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.track.Track

const val FAV_PLAYLISTS_SHOWN = 6

const val REPLAY_MIN_TO_SHOW = 4

const val FORGOTTEN_MIN_TO_SHOW = 4
const val FORGOTTEN_SHOWN = 20

sealed interface HomeBlock {
    val key: String

    data object Moods : HomeBlock {
        override val key: String = "moods"
    }

    data object Recently : HomeBlock {
        override val key: String = "recently"
    }

    data class FavPlaylists(
        val items: List<FavPlaylist>,
    ) : HomeBlock {
        override val key: String = "fav-playlists"
    }

    data class Shelf(
        val def: ShelfDef,
    ) : HomeBlock {
        override val key: String get() = "shelf-${def.id}"
    }

    data class FavArtists(
        val artists: List<FavArtist>,
    ) : HomeBlock {
        override val key: String = "fav-artists"
    }

    data class Recommendation(
        val section: RecSection,
        val compact: Boolean,
    ) : HomeBlock {
        override val key: String get() = "rec-${section.id}"
    }

    data class Replay(
        val tracks: List<Track>,
    ) : HomeBlock {
        override val key: String = "replay"
    }

    data class SpeedDial(
        val tracks: List<Track>,
        val pinnedKeys: Set<String>,
        val surprisePinned: Boolean = false,
        val surprisePool: List<Track> = tracks,
        val links: List<PinnedLink> = emptyList(),
        val surpriseSongsOnly: Boolean = false,
    ) : HomeBlock {
        override val key: String = "speed-dial"
    }

    data class Forgotten(
        val tracks: List<Track>,
    ) : HomeBlock {
        override val key: String = "forgotten"
    }
}

fun homeBlocks(
    feed: HomeFeed,
    hasRecent: Boolean,
    shelves: List<ShelfDef> = HOME_SHELVES,
    speedDialPins: List<Track>? = null,
    surprisePinned: Boolean = false,
    speedDialLinks: List<PinnedLink> = emptyList(),
): List<HomeBlock> {
    val ordered = rankShelves(shelves, feed.taste)
    return buildList {
        if (speedDialPins != null) {
            val recs = (feed.sections.firstOrNull { it.id == QUICK_PICKS_SECTION_ID }?.tracks ?: emptyList()) + feed.forgotten
            val tiles = mergeSpeedDial(speedDialPins, recs, limit = SPEED_DIAL_TILE_LIMIT - speedDialLinks.size)
            if (speedDialPins.isNotEmpty() || speedDialLinks.isNotEmpty() || surprisePinned || tiles.size >= SPEED_DIAL_MIN_TO_SHOW) {
                val songsOnly = feed.surprise.size >= SURPRISE_MIN_POOL
                val pool =
                    when {
                        songsOnly -> feed.surprise
                        surprisePinned -> (tiles + feed.replay + feed.forgotten).distinctBy(::radioTrackKey)
                        else -> tiles
                    }
                add(HomeBlock.SpeedDial(tiles, speedDialPins.mapTo(HashSet()) { radioTrackKey(it) }, surprisePinned, pool, speedDialLinks, songsOnly))
            }
        }
        if (hasRecent) add(HomeBlock.Recently)
        val recs = feed.sections.mapIndexed { i, section -> HomeBlock.Recommendation(section, compact = i == 0) }
        val curated = ordered.map { HomeBlock.Shelf(it) }
        recs.firstOrNull()?.let { add(it) }
        curated.getOrNull(0)?.let { add(it) }
        add(HomeBlock.Moods)
        if (feed.favPlaylists.isNotEmpty()) add(HomeBlock.FavPlaylists(feed.favPlaylists.take(FAV_PLAYLISTS_SHOWN)))
        curated.getOrNull(1)?.let { add(it) }
        if (feed.favArtists.isNotEmpty()) add(HomeBlock.FavArtists(feed.favArtists))
        val moreRecs = recs.drop(1)
        val moreShelves = curated.drop(2)
        for (i in 0 until maxOf(moreRecs.size, moreShelves.size)) {
            moreRecs.getOrNull(i)?.let { add(it) }
            moreShelves.getOrNull(i)?.let { add(it) }
        }
        if (feed.replay.size >= REPLAY_MIN_TO_SHOW) add(HomeBlock.Replay(feed.replay))
        if (feed.forgotten.size >= FORGOTTEN_MIN_TO_SHOW) add(HomeBlock.Forgotten(feed.forgotten.take(FORGOTTEN_SHOWN)))
    }
}

fun splitFavArtists(artists: List<FavArtist>): Pair<FavArtist, List<FavArtist>>? =
    artists.firstOrNull()?.let { it to artists.drop(1) }

private const val SURPRISE_MIN_POOL = 4
