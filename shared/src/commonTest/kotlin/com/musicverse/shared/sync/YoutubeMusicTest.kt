package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.YoutubeMusicAuth
import com.musicverse.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YoutubeMusicTest {
    @Test
    fun sapisidhashMemakaiFormatDetikSapisidOrigin() {
        var seen = ""
        val auth =
            YoutubeMusicAuth.authorization("A=1; SAPISID=abc; B=2", 1700000000L, Sha1Hex { seen = it; "HASH" })
        assertEquals("SAPISIDHASH 1700000000_HASH", auth)
        assertEquals("1700000000 abc https://music.youtube.com", seen)
    }

    @Test
    fun tanpaSapisidTidakAdaAuth() {
        assertNull(YoutubeMusicAuth.authorization("A=1", 1L, Sha1Hex { "x" }))
    }

    private val playlistTracksJson =
        """
        {"contents":{"list":[{"musicResponsiveListItemRenderer":{
          "playlistItemData":{"videoId":"abcdefghijk"},
          "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"u1"},{"url":"u2"}]}}},
          "flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Judul Lagu"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
              {"text":"Artis Satu","navigationEndpoint":{"browseEndpoint":{"browseId":"UC111"}}},
              {"text":" & "},
              {"text":"Artis Dua","navigationEndpoint":{"browseEndpoint":{"browseId":"UC222"}}}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
              {"text":"Album X","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_1"}}}]}}}],
          "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"3:45"}]}}}]
        }}],
        "continuations":[{"nextContinuationData":{"continuation":"TOKEN1"}}]}}
        """.trimIndent()

    @Test
    fun parserLaguMengambilIdJudulArtisAlbumDurasi() {
        val page = Json.parseToJsonElement(playlistTracksJson)
        val track = YoutubeMusicLibraryProvider.parseTracks(page).single()
        assertEquals("abcdefghijk", track.providerId)
        assertEquals("Judul Lagu", track.track.title)
        assertEquals("Artis Satu, Artis Dua", track.track.artistText)
        assertEquals("Album X", track.track.album)
        assertEquals(225, track.track.durationSeconds)
        assertEquals("u2", track.track.coverUrl)
        assertEquals("TOKEN1", YoutubeMusicLibraryProvider.continuationToken(page))
    }

    @Test
    fun parserPlaylistMelewatiLikedMusicDanItemTanpaId() {
        val json =
            """
            {"grid":[
             {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Playlist Baru"}]}}},
             {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Liked Music"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLLM"}}}},
             {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Santai"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL123"}}}}]}
            """.trimIndent()
        val refs = YoutubeMusicLibraryProvider.parsePlaylistRefs(Json.parseToJsonElement(json))
        assertEquals(listOf("PL123"), refs.map { it.id })
        assertEquals("Santai", refs.single().name)
    }
    @Test
    fun artisDiikutiDibacaDariBarisBrowseIdUc() {
        val json =
            """
            {"contents":[{"musicResponsiveListItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"UCabc"}},
              "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"u1"}]}}},
              "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"NDX A.K.A."}]}}}]
            }},{"musicResponsiveListItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLxyz"}},
              "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"bukan artis"}]}}}]
            }}]}
            """.trimIndent()
        val refs = YoutubeMusicLibraryProvider.parseArtistRefs(Json.parseToJsonElement(json))
        assertEquals(listOf("UCabc"), refs.map { it.id })
        assertEquals("NDX A.K.A.", refs.single().name)
    }

    @Test
    fun podcastTersimpanHanyaBrowseIdMpsp() {
        val json =
            """
            {"items":[{"musicTwoRowItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPabc"}},
              "title":{"runs":[{"text":"Podcast Satu"}]}
            }},{"musicTwoRowItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_1"}},
              "title":{"runs":[{"text":"Album"}]}
            }}]}
            """.trimIndent()
        val refs = YoutubeMusicLibraryProvider.parsePodcastRefs(Json.parseToJsonElement(json))
        assertEquals(listOf("MPSPabc"), refs.map { it.id })
    }
}
