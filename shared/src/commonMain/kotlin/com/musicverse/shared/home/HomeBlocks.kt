package com.musicverse.shared.home

import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track

/** Maks. playlist favorit di Beranda (legacy `.slice(0, 6)`). */
const val FAV_PLAYLISTS_SHOWN = 6

/** Minimal lagu "Dengar lagi" supaya deretan tampil (legacy `replay.length >= 4`). */
const val REPLAY_MIN_TO_SHOW = 4

/** "Favorit yang terlupakan": tampil bila >= 4 lagu, paling banyak 20 kartu. */
const val FORGOTTEN_MIN_TO_SHOW = 4
const val FORGOTTEN_SHOWN = 20

/** Satu blok vertikal Beranda di bawah header, sudah berurutan. [key] stabil untuk daftar malas. */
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

    /** Rekomendasi pertama [compact] = petak lagu 3 baris yang digeser; sisanya deretan kartu menyamping. */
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

    /**
     * Speed dial (cara Metrolist): sematan pengguna dulu, lalu rekomendasi; petak "Kejutan" memutar radio dari lagu acak.
     * [pinnedKeys] = [radioTrackKey] lagu tersemat (untuk lencana).
     */
    data class SpeedDial(
        val tracks: List<Track>,
        val pinnedKeys: Set<String>,
        /** Petak Kejutan disematkan ([SpeedDialPins.surprisePinned]). */
        val surprisePinned: Boolean = false,
        /**
         * Lagu yang bisa dipilih Kejutan: petak yang tampil; bila Kejutan disematkan ditambah "Dengar lagi" + terlupakan.
         * Tautan ([links]) juga ikut undian ([pickSurpriseTarget]), bukan hanya lagu.
         */
        val surprisePool: List<Track> = tracks,
        /** Playlist/artis/album tersemat; tampil setelah petak Kejutan, sebelum lagu. */
        val links: List<PinnedLink> = emptyList(),
        /** true = undian hanya dari [surprisePool]; tautan tidak ikut. */
        val surpriseSongsOnly: Boolean = false,
    ) : HomeBlock {
        override val key: String = "speed-dial"
    }

    /** "Favorit yang terlupakan": lagu yang dulu sering diputar tetapi 30 hari terakhir hampir tidak ([forgottenFavorites]). */
    data class Forgotten(
        val tracks: List<Track>,
    ) : HomeBlock {
        override val key: String = "forgotten"
    }
}

/**
 * Urutan blok Beranda (tata letak gaya Mochy): Speed dial (petak ringkas di puncak, bila dipasang) ->
 * terakhir diputar -> rekomendasi pertama -> kurasi -> suasana -> playlist favorit -> kurasi -> artis favorit ->
 * rekomendasi dan kurasi sisanya berselang-seling -> "Dengar lagi" -> terlupakan. Blok tanpa isi tidak dimasukkan
 * (pengguna baru tidak melihat kotak kosong); deretan kurasi selalu dimasukkan karena kosongnya baru diketahui setelah
 * dimuat. [hasRecent] = "Terakhir diputar" punya isi ([recentlyPlayed] tidak kosong).
 */
fun homeBlocks(
    feed: HomeFeed,
    hasRecent: Boolean,
    shelves: List<ShelfDef> = HOME_SHELVES,
    /** Sematan Speed dial; null = fitur tidak dipasang (blok tidak pernah muncul). */
    speedDialPins: List<Track>? = null,
    surprisePinned: Boolean = false,
    speedDialLinks: List<PinnedLink> = emptyList(),
): List<HomeBlock> {
    // Selera cukup = deretan bertanda diurutkan ulang ([rankShelves]); belum cukup = urutan bawaan.
    val ordered = rankShelves(shelves, feed.taste)
    return buildList {
        if (speedDialPins != null) {
            val recs = (feed.sections.firstOrNull { it.id == QUICK_PICKS_SECTION_ID }?.tracks ?: emptyList()) + feed.forgotten
            // Tautan memakai petak dari batas yang sama dengan lagu: lagu rekomendasi mengisi sisanya, sematan tidak terpotong.
            val tiles = mergeSpeedDial(speedDialPins, recs, limit = SPEED_DIAL_TILE_LIMIT - speedDialLinks.size)
            if (speedDialPins.isNotEmpty() || speedDialLinks.isNotEmpty() || surprisePinned || tiles.size >= SPEED_DIAL_MIN_TO_SHOW) {
                // Kolam ala Mochy bila cukup (lagu saja); pengguna baru jatuh ke isi petak seperti sebelumnya.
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

/** Artis favorit: yang teratas tampil besar, sisanya gelembung kecil (legacy `HomeArtists`). */
fun splitFavArtists(artists: List<FavArtist>): Pair<FavArtist, List<FavArtist>>? =
    artists.firstOrNull()?.let { it to artists.drop(1) }

/** Kolam undian "Kejutan" minimal sebelum dipakai. */
private const val SURPRISE_MIN_POOL = 4
