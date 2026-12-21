package com.musicverse.shared.share

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedPlaylistTest {
    private fun track(
        id: String,
        title: String = "Lagu $id",
        url: String? = "https://open.spotify.com/track/$id",
    ) = Track(TrackId(id), title, "Artis", "Album", 200, "https://i.scdn.co/image/$id", url, null)

    @Test
    fun laguBerkasPerangkatDibuangDanDihitung() {
        val prepared = prepareForShare("  Favorit   saya ", listOf(track("a"), track("b", url = "local:123"), track("c")))
        assertNotNull(prepared)
        assertEquals("Favorit saya", prepared.playlist.title)
        assertEquals(2, prepared.playlist.tracks.size)
        assertEquals(1, prepared.skippedLocal)
        assertFalse(prepared.truncated)
    }

    @Test
    fun namaKosongAtauTanpaLaguYangBisaDibagikanMenghasilkanNull() {
        assertNull(prepareForShare("   ", listOf(track("a"))))
        assertNull(prepareForShare("Lokal", listOf(track("a", url = "local:1"))))
        assertNull(prepareForShare("Kosong", emptyList()))
    }

    @Test
    fun daftarDipotongDiBatasJumlah() {
        val many = (1..MAX_SHARE_TRACKS + 5).map { track("t$it") }
        val prepared = prepareForShare("Besar", many)
        assertNotNull(prepared)
        assertEquals(MAX_SHARE_TRACKS, prepared.playlist.tracks.size)
        assertTrue(prepared.truncated)
    }

    @Test
    fun episodePodcastMembawaRef() {
        val prepared = prepareForShare("Podcast", listOf(track("ytpod:abc123", url = null)))
        assertNotNull(prepared)
        val shared = prepared.playlist.tracks.single()
        assertEquals("ytpod:abc123", shared.ref)
        assertEquals(TrackId("ytpod:abc123"), shared.toTrack(TrackId("baru-1")).id)
    }

    @Test
    fun laguBiasaMemakaiIdBaruDariPenerima() {
        val shared = prepareForShare("X", listOf(track("a")))!!.playlist.tracks.single()
        assertNull(shared.ref)
        assertEquals(TrackId("baru-1"), shared.toTrack(TrackId("baru-1")).id)
    }

    @Test
    fun jsonBolakBalikSama() {
        val original = prepareForShare("Bolak Balik", listOf(track("a"), track("b")))!!.playlist
        val text = original.tracksJson().toString()
        val back = parseSharedPlaylist(original.title, Json.parseToJsonElement(text))
        assertEquals(original, back)
    }

    @Test
    fun dataRusakDitolakSeluruhnya() {
        val ok = buildJsonObject { put("t", "Judul") }
        val noTitle = buildJsonObject { put("a", "Artis") }
        assertNull(parseSharedPlaylist("Judul", JsonArray(listOf(ok, noTitle))))
        assertNull(parseSharedPlaylist("Judul", JsonArray(listOf(JsonPrimitive("bukan objek")))))
        assertNull(parseSharedPlaylist("Judul", JsonArray(emptyList())))
        assertNull(parseSharedPlaylist("Judul", JsonObject(emptyMap())))
        assertNull(parseSharedPlaylist("   ", JsonArray(listOf(ok))))
        assertNull(parseSharedPlaylist("Judul", null))
    }

    @Test
    fun tautanBukanHttpsDiabaikan() {
        val obj = buildJsonObject {
            put("t", "Judul")
            put("c", "http://tidak-aman/x.jpg")
            put("u", "javascript:alert(1)")
        }
        val parsed = parseSharedPlaylist("Judul", JsonArray(listOf(obj)))!!.tracks.single()
        assertNull(parsed.coverUrl)
        assertNull(parsed.url)
    }

    @Test
    fun satuLaguDibagikanSebagaiTautanBerisiSatuLagu() {
        val prepared = prepareForShare("  Lagu   Satu ", listOf(track("a")))
        assertNotNull(prepared)
        assertEquals("Lagu Satu", prepared.playlist.title)
        assertEquals(1, prepared.playlist.tracks.size)
        assertEquals(0, prepared.skippedLocal)
        assertFalse(prepared.truncated)
    }

    @Test
    fun satuLaguBerkasPerangkatTidakBisaDibagikan() {
        assertNull(prepareForShare("Lagu berkas", listOf(track("a", url = "local:42"))))
    }
}
