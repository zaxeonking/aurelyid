package com.musicverse.shared.data.mapper

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.ProviderListKey
import com.musicverse.shared.data.dto.parseDeezerAlbums
import com.musicverse.shared.data.dto.parseDeezerArtists
import com.musicverse.shared.data.dto.parseDeezerGenres
import com.musicverse.shared.data.dto.parseDeezerTracks
import com.musicverse.shared.data.dto.parseFirstTrackArtist
import com.musicverse.shared.data.dto.parseItunesRows
import com.musicverse.shared.data.dto.parseProviderList
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Semua ekspektasi diambil dengan menjalankan `artistApi.ts` legacy di Node dengan `pluginFetch` palsu (`08` §5);
 * fixture sintetis (G3).
 */
class CatalogMapperTest {
    private fun rows(
        json: String,
        key: String = ProviderListKey.DEEZER,
    ): List<JsonElement> = assertIs<Outcome.Ok<List<JsonElement>>>(parseProviderList(json, key)).value

    private fun track(
        id: String,
        title: String,
        artist: String = "",
        album: String = "",
        seconds: Int? = null,
        cover: String? = null,
        url: String,
    ) = Track(TrackId(id), title, artist, album, seconds, cover, url, null)

    // ---------- artis ----------

    @Test
    fun artistSearchDedupesDropsInvalidAndSortsByFansStably() {
        val body =
            """{"data":[
              {"id":1,"name":"Ungu","picture_big":"https://x/artist/abc/big.jpg","nb_fan":100},
              {"id":2,"name":"UNGU","picture_medium":"https://x/artist//250x250.jpg","nb_fan":500},
              {"id":1,"name":"Dup","nb_fan":9},
              {"id":0,"name":"Zero"},
              {"name":"NoId"},
              {"id":3,"name":"","nb_fan":1},
              {"id":4,"name":"Tie1","nb_fan":100},
              {"id":5,"name":"Tie2","nb_fan":100},
              {"id":6,"name":"Blank","picture_big":"","picture_medium":"https://x/m.jpg"},
              {"id":7,"name":"Md5","picture_big":"https://x/d41d8cd98f00b204e9800998ecf8427e/a.jpg"},
              {"id":"8","name":"StrId","nb_fan":7.9},
              {"id":9,"name":"Neg","nb_fan":-5}
            ]}"""
        assertEquals(
            listOf(
                Artist("2", "UNGU", null, 500),
                Artist("1", "Ungu", "https://x/artist/abc/big.jpg", 100),
                Artist("4", "Tie1", null, 100),
                Artist("5", "Tie2", null, 100),
                // Legacy menyimpan 7.9; Kotlin memotong ke 7 (`08` D10).
                Artist("8", "StrId", null, 7),
                Artist("6", "Blank", "https://x/m.jpg", 0),
                Artist("7", "Md5", null, 0),
                Artist("9", "Neg", null, -5),
            ),
            mapArtistSearch(parseDeezerArtists(rows(body))),
        )
    }

    @Test
    fun chartAndGenreArtistsKeepOrderAndDuplicates() {
        val body =
            """{"data":[
              {"id":1,"name":"A","nb_fan":5,"picture_big":"https://x/artist/1/b"},
              {"id":1,"name":"A2"},
              {"id":2,"name":"B","picture_medium":"https://x/artist//m"},
              {"name":"NoId"}
            ]}"""
        assertEquals(
            listOf(
                Artist("1", "A", "https://x/artist/1/b", 5),
                Artist("1", "A2", null, 0),
                Artist("2", "B", null, 0),
            ),
            mapArtistChart(parseDeezerArtists(rows(body))),
        )
    }

    @Test
    fun trackArtistComesFromFirstRowWithZeroFans() {
        val ok =
            """{"data":[{"id":1,"title":"x","artist":{"id":77,"name":"Penyanyi",
            "picture_big":"https://x/artist/77/b","nb_fan":999}}]}"""
        assertEquals(
            Artist("77", "Penyanyi", "https://x/artist/77/b", 0),
            mapTrackArtist(parseFirstTrackArtist(rows(ok))),
        )
        assertNull(mapTrackArtist(parseFirstTrackArtist(rows("""{"data":[]}"""))))
        assertNull(mapTrackArtist(parseFirstTrackArtist(rows("""{"data":[{"id":1,"artist":{"name":"X"}}]}"""))))
    }

    // ---------- genre ----------

    @Test
    fun genresDropIdZeroAndMissingFields() {
        val body =
            """{"data":[
              {"id":0,"name":"Semua","picture_medium":"p0"},
              {"id":132,"name":"Pop","picture_medium":"https://p/pop"},
              {"id":116,"name":"Rap/Hip Hop"},
              {"id":5,"name":""},
              {"name":"NoId"}
            ]}"""
        assertEquals(
            listOf(Genre("132", "Pop", "https://p/pop"), Genre("116", "Rap/Hip Hop", null)),
            mapGenres(parseDeezerGenres(rows(body))),
        )
    }

    // ---------- album ----------

    @Test
    fun albumsAreNewestFirstOneTitlePerNormalizedTitleWithKinds() {
        val body =
            """{"data":[
              {"id":31,"title":"Lama","cover_medium":"c1","release_date":"2005-03-01","record_type":"album"},
              {"id":32,"title":"Baru","cover_medium":"","release_date":"2020-11-10","record_type":"single"},
              {"id":33,"title":"LAMA","release_date":"2006-01-01","record_type":"ep"},
              {"id":34,"title":"Tanpa Tanggal","record_type":"compile"},
              {"id":35,"title":"Aneh","release_date":"2019","record_type":"Remix"},
              {"id":36,"title":"Kosong","release_date":"2018-05-05","record_type":""},
              {"id":37,"title":"Tanpa Tipe","release_date":"2018-05-05"},
              {"id":0,"title":"IdNol","release_date":"2030-01-01"},
              {"id":38,"title":"","release_date":"2031-01-01"},
              {"id":39,"title":"Ünï","release_date":"2017-01-01","record_type":"ÉP"},
              {"id":40,"title":"uni","release_date":"2016-01-01"},
              {"id":41,"title":"Pendek","release_date":"20","record_type":"ß"}
            ]}"""
        assertEquals(
            listOf(
                Album("32", "Baru", null, "2020", "Single", false),
                Album("35", "Aneh", null, "2019", "Remix", false),
                Album("36", "Kosong", null, "2018", "Album", false),
                Album("37", "Tanpa Tipe", null, "2018", "Album", false),
                Album("39", "Ünï", null, "2017", "Ép", false),
                Album("33", "LAMA", null, "2006", "EP", false),
                Album("41", "Pendek", null, "20", "SS", false),
                Album("34", "Tanpa Tanggal", null, null, "Compilation", false),
            ),
            mapArtistAlbums(parseDeezerAlbums(rows(body))),
        )
    }

    @Test
    fun albumsFromTracksGroupByNormalizedNameAndFillCoverFromLaterTrack() {
        fun song(
            album: String,
            cover: String? = null,
        ) = track("x", "t", album = album, cover = cover, url = "u")
        val tracks =
            listOf(
                song("  Alb Satu  "),
                song("alb satu", "c1"),
                song("ALB  SATU", "c2"),
                song(""),
                song("   "),
                song("Ünï", "cu"),
                song("uni"),
                song("Zed"),
            )
        assertEquals(
            listOf(
                Album("local:alb satu", "Alb Satu", "c1", null, "3 songs", true),
                Album("local:uni", "Ünï", "cu", null, "2 songs", true),
                Album("local:zed", "Zed", null, null, "1 song", true),
            ),
            albumsFromTracks(tracks),
        )
    }

    // ---------- lagu Deezer ----------

    @Test
    fun deezerTracksUseDzIdsAndLegacyFallbacks() {
        val body =
            """{"data":[
              {"id":11,"title":"Satu","duration":185.6,"link":"https://dz/1","artist":{"name":"A"},
               "album":{"title":"Alb","cover_medium":"https://c/1"}},
              {"id":0,"title":"NolId","duration":0},
              {"title":"TanpaId","duration":59.5},
              {"id":12,"title":"","duration":10},
              {"id":13},
              {"id":14,"title":"Pendek","duration":0.4,"link":""},
              {"id":15,"title":"Spasi & Ünï","duration":3725,"album":{"title":null}},
              {"id":"abc","title":"StrId","duration":-3},
              {"id":16,"title":"Frak","duration":0.5}
            ]}"""
        val search = "https://www.deezer.com/search/"
        assertEquals(
            listOf(
                track("dz-11", "Satu", "A", "Alb", 186, "https://c/1", "https://dz/1"),
                track("dz-0", "NolId", url = search + "NolId"),
                track("dz-2", "TanpaId", seconds = 60, url = search + "TanpaId"),
                // `link` kosong tetap kosong (legacy memakai `??`).
                track("dz-14", "Pendek", url = ""),
                track("dz-15", "Spasi & Ünï", seconds = 3725, url = search + "Spasi%20%26%20%C3%9Cn%C3%AF"),
                track("dz-abc", "StrId", url = search + "StrId"),
                track("dz-16", "Frak", seconds = 1, url = search + "Frak"),
            ),
            mapDeezerTracks(parseDeezerTracks(rows(body))),
        )
    }

    @Test
    fun albumTracksUseAlbumNameCoverAndFallbackArtist() {
        val body =
            """{"data":[
              {"id":41,"title":"T1","duration":100,"artist":{"name":"Feat"},"link":"https://dz/41"},
              {"title":"T2","duration":90},
              {"id":0,"title":"T3"},
              {"id":42},
              {"id":43,"title":"T4","duration":61,"link":""}
            ]}"""
        val search = "https://www.deezer.com/search/"
        val withCover = Album("31", "Lama", "c1", "2005", "Album", false)
        assertEquals(
            listOf(
                track("dz-41", "T1", "Feat", "Lama", 100, "c1", "https://dz/41"),
                track("dz-31-1", "T2", "Ungu", "Lama", 90, "c1", search + "T2"),
                track("dz-0", "T3", "Ungu", "Lama", null, "c1", search + "T3"),
                track("dz-43", "T4", "Ungu", "Lama", 61, "c1", ""),
            ),
            mapAlbumTracks(parseDeezerTracks(rows(body)), withCover, "Ungu"),
        )
        val noCover = mapAlbumTracks(parseDeezerTracks(rows(body)), withCover.copy(coverUrl = null), "Ungu")
        assertTrue(noCover.all { it.coverUrl == null })
    }

    // ---------- iTunes dan gabungan ----------

    private val artistsBody =
        """{"results":[
          {"artistId":900,"artistName":"UNGU"},
          {"artistId":901,"artistName":"Ungu Band"},
          {"artistId":902,"artistName":"ungu"},
          {"artistId":900,"artistName":"Ungu"},
          {"artistId":903,"artistName":"Ungu"},
          {"artistId":904,"artistName":"Ungu"},
          {"artistId":0,"artistName":"Ungu"},
          {"artistName":"Ungu"},
          {"artistId":905}
        ]}"""

    private val songs900 =
        """{"results":[
          {"wrapperType":"artist","artistName":"Ungu"},
          {"wrapperType":"track","trackId":5001,"trackName":"DEMI WAKTU","artistName":"Ungu","collectionName":"Alb2",
           "trackTimeMillis":210400,"artworkUrl100":"https://a/100x100bb.jpg","trackViewUrl":"https://it/5001"},
          {"wrapperType":"track","trackId":5002,"trackName":"Lagu Baru","artistName":"Ungu","collectionName":"Alb3",
           "trackTimeMillis":0,"artworkUrl100":"https://a/100x100/100x100.jpg"},
          {"wrapperType":"track","trackName":"Tanpa Id","trackTimeMillis":61500},
          {"wrapperType":"collection","trackName":"Bukan Lagu"},
          {"wrapperType":"track","trackId":0,"trackName":"Id Nol & Spasi"},
          {"wrapperType":"track","trackId":5003}
        ]}"""

    private val songs902 =
        """{"results":[{"wrapperType":"track","trackId":6001,"trackName":"Lagu Orang Lain",
          "artistName":"ungu","collectionName":"X"}]}"""

    private val itunes = "https://itunes.apple.com/search?term="

    @Test
    fun itunesProfilesMatchExactNormalizedNameUpToThree() {
        val ids = pickItunesProfileIds(parseItunesRows(rows(artistsBody, ProviderListKey.ITUNES)), "Ungu")
        assertEquals(listOf("900", "902", "903"), ids)
    }

    @Test
    fun itunesTracksUseItIdsBiggerCoverAndFallbackUrl() {
        val tracks = mapItunesTracks(parseItunesRows(rows(songs900, ProviderListKey.ITUNES)), "900")
        assertEquals(
            listOf(
                track("it-5001", "DEMI WAKTU", "Ungu", "Alb2", 210, "https://a/300x300bb.jpg", "https://it/5001"),
                // Hanya kemunculan PERTAMA "100x100" diganti, seperti `replace` JS.
                track(
                    "it-5002",
                    "Lagu Baru",
                    "Ungu",
                    "Alb3",
                    null,
                    "https://a/300x300/100x100.jpg",
                    itunes + "Lagu%20Baru",
                ),
                track("it-900-2", "Tanpa Id", seconds = 62, url = itunes + "Tanpa%20Id"),
                track("it-0", "Id Nol & Spasi", url = itunes + "Id%20Nol%20%26%20Spasi"),
            ),
            tracks,
        )
    }

    private val deezerTopBody =
        """{"data":[
          {"id":21,"title":"Para Pencari-Mu","duration":200,"artist":{"name":"Ungu"},
           "album":{"title":"Alb1","cover_medium":"c"},"link":"https://dz/21"},
          {"id":22,"title":"Demi Waktu","duration":210,"artist":{"name":"Ungu"},"album":{"title":"Alb2"}}
        ]}"""

    @Test
    fun mergeKeepsDeezerFirstAcceptsOnlyOverlappingItunesProfilesAndDedupesTitles() {
        val deezer = mapDeezerTracks(parseDeezerTracks(rows(deezerTopBody)))
        val p900 = mapItunesTracks(parseItunesRows(rows(songs900, ProviderListKey.ITUNES)), "900")
        val p902 = mapItunesTracks(parseItunesRows(rows(songs902, ProviderListKey.ITUNES)), "902")
        // Profil 903 gagal dimuat di skenario legacy, jadi tidak ikut daftar.
        val merged = mergeArtistTracks(deezer, listOf(p900, p902))
        assertEquals(
            listOf("dz-21", "dz-22", "it-5002", "it-900-2", "it-0"),
            merged.map { it.id.value },
        )
        assertEquals("Demi Waktu", merged[1].title)
        assertEquals(null, merged[1].coverUrl)
    }

    @Test
    fun mergeWithEmptyDeezerUsesOnlyFirstProfile() {
        val p900 = mapItunesTracks(parseItunesRows(rows(songs900, ProviderListKey.ITUNES)), "900")
        val p902 = mapItunesTracks(parseItunesRows(rows(songs902, ProviderListKey.ITUNES)), "902")
        val merged = mergeArtistTracks(emptyList(), listOf(p900, p902))
        assertEquals(listOf("it-5001", "it-5002", "it-900-2", "it-0"), merged.map { it.id.value })
        assertEquals(210, merged[0].durationSeconds)
    }

    @Test
    fun mergeWithNothingIsEmpty() {
        assertEquals(emptyList(), mergeArtistTracks(emptyList(), emptyList()))
    }
}
