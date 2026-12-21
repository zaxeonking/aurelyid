package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun json(text: String) = Json.parseToJsonElement(text)

private fun nextDataHtml(payload: String) =
    "<html><head><script id=\"__NEXT_DATA__\" type=\"application/json\">$payload</script></head></html>"

class SpotifyDirectDtoTest {
    @Test
    fun formatsDurationLikeLegacy() {
        assertEquals("3:05", formatSpotifyDurationMs(185_000.0))
        assertEquals("0:01", formatSpotifyDurationMs(500.0))
        assertEquals("", formatSpotifyDurationMs(0.0))
        assertEquals("", formatSpotifyDurationMs(null))
        assertEquals("", formatSpotifyDurationMs(-5.0))
    }

    @Test
    fun splitsArtistSubtitleWithNbsp() {
        assertEquals(listOf("A", "B", "C"), splitArtistsSubtitle("A,\u00a0B , C,,"))
        assertEquals(emptyList(), splitArtistsSubtitle(" , "))
    }

    @Test
    fun extractsNextDataAndRejectsBrokenOnes() {
        assertNotNull(extractNextData(nextDataHtml("{\"a\":1}")))
        assertNull(extractNextData("<html></html>"))
        assertNull(extractNextData(nextDataHtml("{broken")))
        assertNull(extractNextData(nextDataHtml("null")))
        assertNull(extractNextData("__NEXT_DATA__ tanpa tag"))
    }

    @Test
    fun tokenFromNextDataWithExpiry() {
        val html =
            nextDataHtml(
                "{\"props\":{\"pageProps\":{\"state\":{\"settings\":{\"session\":" +
                    "{\"accessToken\":\"tok123\",\"accessTokenExpirationTimestampMs\":1700000123999}}}}}}",
            )
        val token = assertNotNull(tokenFromEmbedHtml(html))
        assertEquals("tok123", token.token)
        assertEquals(1_700_000_123L, token.expiresAtS)
    }

    @Test
    fun tokenFromSnakeCaseKeyAndMissingExpiry() {
        val token = assertNotNull(tokenFromEmbedHtml(nextDataHtml("{\"x\":[{\"access_token\":\"abc\"}]}")))
        assertEquals("abc", token.token)
        assertNull(token.expiresAtS)
    }

    @Test
    fun nextDataWithoutTokenDoesNotFallBackToRawRegex() {
        val html = nextDataHtml("{\"a\":1}") + "\"accessToken\":\"raw\""
        assertNull(tokenFromEmbedHtml(html))
    }

    @Test
    fun rawRegexUsedOnlyWhenNextDataUnreadable() {
        val html = "<p>\"accessToken\" : \" raw1 \",\"accessTokenExpirationTimestampMs\": 2000999</p>"
        val token = assertNotNull(tokenFromEmbedHtml(html))
        assertEquals("raw1", token.token)
        assertEquals(2000L, token.expiresAtS)
        assertNull(tokenFromEmbedHtml("<p>nothing</p>"))
    }

    @Test
    fun tokenToStringHidesSecret() {
        assertTrue("tok123" !in SpotifyAccessToken("tok123", 1L).toString())
    }

    @Test
    fun entityFromEmbedHtmlErrors() {
        val ok = nextDataHtml("{\"props\":{\"pageProps\":{\"state\":{\"data\":{\"entity\":{\"name\":\"P\"}}}}}}")
        assertTrue(entityFromEmbedHtml(ok) is Outcome.Ok)
        assertEquals(
            Outcome.Err(MvError.BadResponse(SpotifyEmbedParseError.UNREADABLE)),
            entityFromEmbedHtml("<html></html>"),
        )
        assertEquals(
            Outcome.Err(MvError.BadResponse(SpotifyEmbedParseError.NO_ENTITY)),
            entityFromEmbedHtml(nextDataHtml("{\"props\":{}}")),
        )
    }

    @Test
    fun apiTrackParsesAndDropsLocalOrIdless() {
        val good =
            json(
                "{\"id\":\"abc\",\"name\":\" Song \",\"duration_ms\":185000," +
                "\"artists\":[{\"name\":\"A\"},{\"name\":\"B\"}]," +
                    "\"album\":{\"name\":\"Alb\",\"images\":[{\"url\":\"https://i/c.jpg\"}]}}",
            )
        val track = assertNotNull(parseApiTrack(good))
        assertEquals("Song", track.title)
        assertEquals("A, B", track.artists)
        assertEquals("Alb", track.album)
        assertEquals("3:05", track.duration)
        assertEquals("https://i/c.jpg", track.cover)
        assertEquals("https://open.spotify.com/track/abc", track.url)
        assertNull(parseApiTrack(json("{\"id\":\"abc\",\"name\":\"S\",\"is_local\":true}")))
        assertNull(parseApiTrack(json("{\"name\":\"S\"}")))
        assertNull(parseApiTrack(json("{\"id\":\"abc\",\"name\":\"  \"}")))
        assertNull(parseApiTrack(json("[]")))
    }

    @Test
    fun apiTrackPageReportsItemCountAndNext() {
        val page =
            parseApiTrackPage(
                json("{\"items\":[{\"track\":{\"id\":\"1\",\"name\":\"A\"}},{\"track\":null}],\"next\":\"https://n\"}"),
            )
        assertEquals(2, page.itemCount)
        assertEquals(1, page.tracks.size)
        assertEquals("https://n", page.next)
        assertEquals(0, parseApiTrackPage(json("{\"items\":[]}")).itemCount)
        assertEquals(0, parseApiTrackPage(json("{}")).itemCount)
    }

    @Test
    fun embedTrackUsesSubtitleAndUriFallbacks() {
        val item =
            json(
                "{\"title\":\"T\",\"subtitle\":\"X,\u00a0Y\",\"uri\":\"spotify:track:zzz\",\"duration\":61000," +
                    "\"visualIdentity\":{\"image\":[{\"url\":\"https://v\"}]}}",
            )
        val track = assertNotNull(parseEmbedTrack(item))
        assertEquals("T", track.title)
        assertEquals("X, Y", track.artists)
        assertEquals("https://v", track.cover)
        assertEquals("1:01", track.duration)
        assertEquals("https://open.spotify.com/track/zzz", track.url)
        assertEquals("", parseEmbedTrack(json("{\"name\":\"N\",\"id\":\"1\"}"))?.cover)
    }

    @Test
    fun partnerItemHandlesWrapperAndDirectTrack() {
        val union =
            "{\"id\":\"p1\",\"name\":\"PS\",\"artists\":{\"items\":[" +
            "{\"profile\":{\"name\":\"PA\"}},{\"name\":\"PB\"}]}," +
                "\"albumOfTrack\":{\"name\":\"PAlb\",\"coverArt\":{\"sources\":[{\"url\":\"https://pc\"}]}}," +
                "\"duration\":{\"totalMilliseconds\":120000}}"
        val head = "{\"itemV2\":{\"__typename\":\"TrackResponseWrapper\",\"data\":{"
        val wrapped = json(head + "\"__typename\":\"TrackResponseWrapper\",\"trackUnion\":$union}}}")
        val direct = json(head + "\"__typename\":\"Track\"," + union.drop(1) + "}}")
        val a = assertNotNull(parsePartnerItem(wrapped))
        assertEquals("PA, PB", a.artists)
        assertEquals("2:00", a.duration)
        assertEquals("https://pc", a.cover)
        assertEquals("https://open.spotify.com/track/p1", a.url)
        assertNotNull(parsePartnerItem(direct))
        assertNull(parsePartnerItem(json("{\"itemV2\":{\"data\":{\"__typename\":\"Episode\"}}}")))
        assertNull(parsePartnerItem(json("{}")))
    }

    @Test
    fun partnerPageReadsInfoTotalsAndUnknownStructure() {
        val data =
            json(
                "{\"data\":{\"playlistV2\":{\"name\":\"List\",\"ownerV2\":{\"data\":{\"name\":\"Me\"}}," +
                    "\"images\":{\"items\":[{\"sources\":[{\"url\":\"https://cv\"}]}]}," +
                    "\"content\":{\"totalCount\":150,\"pagingInfo\":{\"nextOffset\":100},\"items\":[]}}}}",
            )
        val page = assertNotNull(parsePartnerPage(data))
        assertEquals(150, page.declaredTotal)
        assertEquals(100, page.nextOffset)
        assertEquals(SpotifyCollectionInfo("List", "Me", "https://cv"), page.info)
        assertNull(parsePartnerPage(json("{\"data\":{\"playlistV2\":{}}}")))
    }

    @Test
    fun partnerLegacyPageRequiresIds() {
        val page =
            parsePartnerLegacyPage(
                json(
                    "{\"data\":{\"playlistV2\":{\"content\":{\"items\":[" +
                        "{\"itemV2\":{\"data\":{\"id\":\"x\",\"name\":\"N\"}}}," +
                        "{\"itemV2\":{\"data\":{\"name\":\"NoId\"}}}]}}}}",
                ),
            )
        assertEquals(2, page.itemCount)
        assertEquals(1, page.tracks.size)
    }

    @Test
    fun trackMetaFromApiAndYear() {
        val meta =
            assertNotNull(
                trackMetaFromApi(
                    json(
                        "{\"id\":\"t1\",\"name\":\"N\",\"artists\":[{\"name\":\"A\"}],\"duration_ms\":65000," +
                            "\"album\":{\"name\":\"Al\",\"release_date\":\"2019-05-01\"," +
                            "\"images\":[{\"url\":\"https://c\"}]}}",
                    ),
                ),
            )
        val url = "https://open.spotify.com/track/t1"
        assertEquals(SpotifyTrackMetaDto("N", "A", "Al", "1:05", 2019, "https://c", url), meta)
        assertNull(trackMetaFromApi(json("{\"name\":\"N\"}")))
        assertNull(trackMetaFromApi(json("{\"id\":\"1\",\"album\":{\"release_date\":\"0999\"}}")))
        assertNull(trackMetaFromApi(json("{\"id\":\"1\",\"name\":\"N\",\"album\":{\"release_date\":\"0999\"}}"))?.year)
    }

    @Test
    fun searchTracksNullWhenItemsNotArray() {
        assertNull(parseApiSearchTracks(json("{\"tracks\":{}}")))
        assertEquals(
            1,
            parseApiSearchTracks(json("{\"tracks\":{\"items\":[{\"id\":\"1\",\"name\":\"A\"},{\"x\":1}]}}"))?.size,
        )
    }

    @Test
    fun trackMetaFromEntityFallsBackToGivenId() {
        val entity =
            json(
                "{\"name\":\"E\",\"subtitle\":\"S1, S2\",\"duration\":30000," +
                    "\"releaseDate\":{\"isoString\":\"2020-01-01T00:00:00Z\"}}",
            ) as JsonObject
        val meta = assertNotNull(trackMetaFromEntity(entity, "fb"))
        assertEquals("S1, S2", meta.artist)
        assertEquals("0:30", meta.duration)
        assertEquals(2020, meta.year)
        assertEquals("https://open.spotify.com/track/fb", meta.spotifyUrl)
        assertNull(trackMetaFromEntity(json("{}") as JsonObject, "fb"))
    }

    @Test
    fun infoAndTracksFromEntity() {
        val entity =
            json(
                "{\"name\":\"Pl\",\"subtitle\":\"Auth\",\"coverArt\":{\"sources\":[{\"url\":\"https://c\"}]}," +
                    "\"trackList\":[{\"title\":\"T\",\"uri\":\"spotify:track:q\"},{\"title\":\"\"}]}",
            ) as JsonObject
        assertEquals(SpotifyCollectionInfo("Pl", "Auth", "https://c"), infoFromEntity(entity))
        assertEquals(1, tracksFromEntity(entity).size)
        assertEquals(emptyList(), tracksFromEntity(json("{}") as JsonObject))
    }
}
