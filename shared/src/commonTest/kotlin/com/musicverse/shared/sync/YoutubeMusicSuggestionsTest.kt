package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class YoutubeMusicSuggestionsTest {
    private fun row(
        videoId: String,
        title: String,
        setId: String? = null,
    ): String {
        val set = if (setId != null) ",\"playlistSetVideoId\":\"$setId\"" else ""
        return """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$videoId"$set},"flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$title"}]}}}]}}"""
    }

    @Test
    fun rakSaranTidakIkutSebagaiIsiPlaylist() {
        val page =
            Json.parseToJsonElement(
                """{"contents":{"sectionListRenderer":{"contents":[
                {"musicPlaylistShelfRenderer":{"contents":[${row("own1", "Punya Saya", "s1")}]}},
                {"musicShelfRenderer":{"title":"Suggestions","contents":[${row("sg1", "Saran 1")},${row("sg2", "Saran 2")}]}}
                ]}}}""",
            )
        assertEquals(listOf("own1"), YoutubeMusicLibraryProvider.parseTracks(page).map { it.providerId })
    }

    @Test
    fun tanpaRakPlaylistPakaiBarisBertandaPlaylistSetVideoId() {
        val page =
            Json.parseToJsonElement(
                """{"continuationContents":{"x":[${row("own1", "A", "s1")},${row("sg1", "Saran")}]}}""",
            )
        assertEquals(listOf("own1"), YoutubeMusicLibraryProvider.parseTracks(page).map { it.providerId })
    }

    @Test
    fun hasilPencarianTetapSemuaBaris() {
        val page = Json.parseToJsonElement("""{"c":[${row("a", "A")},${row("b", "B")}]}""")
        assertEquals(listOf("a", "b"), YoutubeMusicLibraryProvider.parseTracks(page).map { it.providerId })
    }

    @Test
    fun halamanPlaylistTanpaRakDanTanpaBarisBertandaTidakMengambilSaran() {
        val page = Json.parseToJsonElement("""{"continuationContents":{"x":[${row("sg1", "Saran 1")},${row("sg2", "Saran 2")}]}}""")
        assertEquals(emptyList(), YoutubeMusicLibraryProvider.parsePlaylistTracks(page).map { it.providerId })
    }

    @Test
    fun halamanPlaylistBentukBaruHanyaBarisBertanda() {
        val page =
            Json.parseToJsonElement(
                """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
                ${row("own2", "B", "s2")},${row("sg1", "Saran")}]}}]}""",
            )
        assertEquals(listOf("own2"), YoutubeMusicLibraryProvider.parsePlaylistTracks(page).map { it.providerId })
    }

    @Test
    fun tokenRakSaranTidakDiikuti() {
        val page =
            Json.parseToJsonElement(
                """{"c":[
                {"musicPlaylistShelfRenderer":{"contents":[${row("own1", "A", "s1")}]}},
                {"musicShelfRenderer":{"title":"Suggestions","continuations":[{"nextContinuationData":{"continuation":"SARAN"}}]}}
                ]}""",
            )
        assertEquals(null, YoutubeMusicLibraryProvider.playlistContinuationToken(page))
    }

    @Test
    fun tokenIsiPlaylistDiikuti() {
        val page =
            Json.parseToJsonElement(
                """{"c":[{"musicPlaylistShelfRenderer":{"contents":[${row("own1", "A", "s1")},
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"ISI"}}}}]}}]}""",
            )
        assertEquals("ISI", YoutubeMusicLibraryProvider.playlistContinuationToken(page))
    }
}
