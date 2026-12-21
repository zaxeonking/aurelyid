package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YoutubeMusicAccountTest {
    @Test
    fun profilDariAccountMenu() {
        val page =
            Json.parseToJsonElement(
                """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
                "accountName":{"runs":[{"text":"Zaxeon"}]},
                "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s48"},{"url":"https://yt3.ggpht.com/a=s88"}]},
                "channelHandle":{"runs":[{"text":"@zaxeon"}]}}}}}}}]}""",
            )
        val info = YoutubeMusicLibraryProvider.parseProfile(page)!!
        assertEquals("Zaxeon", info.name)
        assertEquals("https://yt3.ggpht.com/a=s88", info.avatarUrl)
        assertNull(YoutubeMusicLibraryProvider.parseProfile(Json.parseToJsonElement("""{"x":1}""")))
    }

    @Test
    fun daftarAlbumHanyaMpre() {
        val page =
            Json.parseToJsonElement(
                """{"items":[
                {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Album A"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_1"}},"thumbnailRenderer":{"thumbnails":[{"url":"https://c/1.jpg"}]}}},
                {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Playlist"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL1"}}}}]}""",
            )
        val refs = YoutubeMusicLibraryProvider.parseAlbumRefs(page)
        assertEquals(listOf("MPREb_1"), refs.map { it.id })
        assertEquals("Album A", refs.single().name)
    }

    @Test
    fun laguAlbumDiisiDariKepalaHalaman() {
        val page =
            Json.parseToJsonElement(
                """{"header":{"musicResponsiveHeaderRenderer":{
                "title":{"runs":[{"text":"Album A"}]},
                "thumbnail":{"thumbnails":[{"url":"https://c/cover.jpg"}]},
                "straplineTextOne":{"runs":[{"text":"Artis Satu","navigationEndpoint":{"browseEndpoint":{"browseId":"UC111"}}}]}}},
                "rows":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"vid1"},"flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Lagu 1"}]}}}]}}]}""",
            )
        val t = YoutubeMusicLibraryProvider.parseAlbumTracks(page).single().track
        assertEquals("Lagu 1", t.title)
        assertEquals("Artis Satu", t.artistText)
        assertEquals("Album A", t.album)
        assertEquals("https://c/cover.jpg", t.coverUrl)
    }
}
