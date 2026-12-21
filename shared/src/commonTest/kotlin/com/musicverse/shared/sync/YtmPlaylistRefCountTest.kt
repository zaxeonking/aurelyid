package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.YoutubeMusicLibraryProvider
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YtmPlaylistRefCountTest {
    private fun card(vararg subtitle: String): String {
        val runs = subtitle.joinToString(",") { """{"text":"$it"}""" }
        return """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"gatau"}]},"subtitle":{"runs":[$runs]},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL123"}}}}"""
    }

    private fun refs(vararg subtitle: String) = YoutubeMusicLibraryProvider.parsePlaylistRefs(Json.parseToJsonElement("""{"c":[${card(*subtitle)}]}"""))

    @Test
    fun jumlahDiambilDariSubjudul() {
        assertEquals(1, refs("Playlist", " • ", "Zaxeon", " • ", "1 track").single().trackCount)
        assertEquals(1234, refs("Playlist", " • ", "1.234 lagu").single().trackCount)
    }

    @Test
    fun tanpaJumlahDiSubjudulNull() {
        assertNull(refs("Playlist", " • ", "Zaxeon").single().trackCount)
    }
}
