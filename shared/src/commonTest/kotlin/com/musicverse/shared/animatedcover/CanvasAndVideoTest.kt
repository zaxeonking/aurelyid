package com.musicverse.shared.animatedcover

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.YoutubeHitDto
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.domain.audio.PlaybackMetadata
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private class TestClock(var now: Long = 1_000_000_000_000L) : Clock {
    override fun nowMs() = now
}

private const val ID = "4uLU6hMCjMI75M1A2tKUQC"
private const val LINK = "https://open.spotify.com/track/$ID"

private fun canvasBody(
    url: String,
    id: String = ID,
) = """{"canvasesList":[{"trackUri":"spotify:track:$id","canvasUrl":"$url"}]}"""

private fun hit(
    id: String,
    title: String,
    channel: String = "Penyanyi",
    sec: Long? = 200,
) = YoutubeHitDto(id, title, channel, "", sec, "")

class CanvasAndVideoTest {
    // ---- Spotify Canvas ----

    @Test
    fun canvasUsesKnownSpotifyLinkWithoutSearching() =
        runTest {
            val requests = mutableListOf<String>()
            val http = fakeApiHttp(requests) { Reply(canvasBody("https://canvaz.scdn.co/upload/a.mp4")) }
            var searched = false
            val source = SpotifyCanvasSource(http, search = { searched = true; null })
            val cover = source.find("Lagu", "Penyanyi", "Album", 200, LINK)
            assertNotNull(cover)
            assertEquals("https://canvaz.scdn.co/upload/a.mp4", cover.videoUrl)
            assertEquals("spotify", cover.source)
            assertEquals(false, searched)
            assertEquals(1, requests.size)
            assertEquals(true, "trackId=$ID" in requests.single())
        }

    @Test
    fun canvasSearchesWhenNoLinkAndChecksTitleArtistDuration() =
        runTest {
            val http = fakeApiHttp { Reply(canvasBody("https://canvaz.scdn.co/upload/b.mp4")) }
            fun meta(
                title: String,
                artist: String,
                dur: Int?,
            ) = PlaybackMetadata(title, artist, "A", dur, null, null, LINK)

            val ok = SpotifyCanvasSource(http, search = { meta("Lagu", "Penyanyi", 201) })
            assertNotNull(ok.find("Lagu", "Penyanyi", "A", 200, "local:123"))

            val wrongTitle = SpotifyCanvasSource(http, search = { meta("Lagu Lain", "Penyanyi", 200) })
            assertNull(wrongTitle.find("Lagu", "Penyanyi", "A", 200, null))

            val wrongArtist = SpotifyCanvasSource(http, search = { meta("Lagu", "Orang Lain", 200) })
            assertNull(wrongArtist.find("Lagu", "Penyanyi", "A", 200, null))

            val wrongDuration = SpotifyCanvasSource(http, search = { meta("Lagu", "Penyanyi", 260) })
            assertNull(wrongDuration.find("Lagu", "Penyanyi", "A", 200, null))

            val noResult = SpotifyCanvasSource(http, search = { null })
            assertNull(noResult.find("Lagu", "Penyanyi", "A", 200, null))
        }

    @Test
    fun canvasRejectsUntrustedHostsAndForeignTracks() =
        runTest {
            val evil = fakeApiHttp { Reply(canvasBody("https://evil.example/x.mp4")) }
            assertNull(SpotifyCanvasSource(evil, search = { null }).find("L", "P", "A", null, LINK))
            val http = fakeApiHttp { Reply(canvasBody("http://canvaz.scdn.co/insecure.mp4")) }
            assertNull(SpotifyCanvasSource(http, search = { null }).find("L", "P", "A", null, LINK))
            val other = fakeApiHttp { Reply(canvasBody("https://canvaz.scdn.co/x.mp4", id = "0000000000000000000000")) }
            assertNull(SpotifyCanvasSource(other, search = { null }).find("L", "P", "A", null, LINK))
            // Host yang MENGANDUNG scdn.co tetapi bukan subdomainnya tidak dipercaya.
            assertEquals(false, isTrustedCanvasUrl("https://scdn.co.evil.example/x.mp4"))
            assertEquals(true, isTrustedCanvasUrl("https://canvaz.scdn.co/x.mp4"))
        }

    @Test
    fun canvasNotFoundIsMissButServerErrorThrowsSoItRetries() =
        runTest {
            val missing = fakeApiHttp { Reply("{}", HttpStatusCode.NotFound) }
            assertNull(SpotifyCanvasSource(missing, search = { null }).find("L", "P", "A", null, LINK))
            val broken = fakeApiHttp { Reply("oops", HttpStatusCode.InternalServerError) }
            assertFailsWith<CanvasFetchException> {
                SpotifyCanvasSource(broken, search = { null }).find("L", "P", "A", null, LINK)
            }
        }

    // ---- Repositori: klip per lagu lebih dulu, lalu album ----

    @Test
    fun repositoryPrefersTrackClipAndKeepsTracksOfSameAlbumApart() =
        runTest {
            val clock = TestClock()
            val perTrack = TrackCoverSource { title, _, _, _, _ -> if (title == "Satu") AnimatedCover("https://v/satu.mp4", "spotify") else null }
            var albumCalls = 0
            val album = AnimatedCoverSource { _, _, _ -> albumCalls++; AnimatedCover("https://v/album.m3u8", "apple") }
            val repo = AnimatedCoverRepository(listOf(album), clock, trackSources = listOf(perTrack))
            assertEquals("https://v/satu.mp4", repo.find("Satu", "Penyanyi", "Album")?.videoUrl)
            // Lagu lain di album yang sama TIDAK mewarisi klip lagu "Satu": jatuh ke sampul album.
            assertEquals("https://v/album.m3u8", repo.find("Dua", "Penyanyi", "Album")?.videoUrl)
            assertEquals(1, albumCalls)
        }

    @Test
    fun slowTrackChainDoesNotBlockAlbumCover() =
        runTest {
            // Canvas/pihak ketiga macet (tak pernah menjawab): sampul album tetap muncul, bukan menunggu selamanya.
            val stuck = TrackCoverSource { _, _, _, _, _ -> delay(1_000_000); null }
            val album = AnimatedCoverSource { _, _, _ -> AnimatedCover("https://v/album.m3u8", "apple") }
            val repo = AnimatedCoverRepository(listOf(album), TestClock(), trackSources = listOf(stuck))
            assertEquals("https://v/album.m3u8", repo.find("Satu", "Penyanyi", "Album")?.videoUrl)
        }

    @Test
    fun fastTrackClipWinsAndAlbumIsNeverAsked() =
        runTest {
            var albumCalls = 0
            val perTrack = TrackCoverSource { _, _, _, _, _ -> AnimatedCover("https://v/satu.mp4", "spotify") }
            val album = AnimatedCoverSource { _, _, _ -> albumCalls++; AnimatedCover("https://v/album.m3u8", "apple") }
            val repo = AnimatedCoverRepository(listOf(album), TestClock(), trackSources = listOf(perTrack))
            assertEquals("https://v/satu.mp4", repo.find("Satu", "Penyanyi", "Album")?.videoUrl)
            assertEquals(0, albumCalls)
        }

    @Test
    fun repositoryDoesNotMemoizeTrackSourceFailure() =
        runTest {
            var n = 0
            val flaky =
                TrackCoverSource { _, _, _, _, _ ->
                    if (n++ == 0) throw CanvasFetchException("net") else AnimatedCover("https://v/x.mp4", "spotify")
                }
            val repo = AnimatedCoverRepository(emptyList(), TestClock(), trackSources = listOf(flaky))
            assertNull(repo.find("L", "P", "A"))
            assertNotNull(repo.find("L", "P", "A"))
        }

    // ---- Video klip resmi YouTube ----

    @Test
    fun picksOfficialVideoMatchingTitleArtistAndDuration() {
        val hits =
            listOf(
                hit("lyr", "Penyanyi - Lagu (Official Lyric Video)"),
                hit("fan", "Lagu - Penyanyi (Official Video)", channel = "Fan Channel", sec = 400),
                hit("mv", "Penyanyi - Lagu (Official Music Video)", sec = 203),
            )
        assertEquals("mv", pickMusicVideo(hits, "Lagu", "Penyanyi", 200))
    }

    @Test
    fun rejectsWhenUnsureInsteadOfGuessing() {
        // Tanpa penanda "official video" dan bukan dari kanal artisnya.
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu", channel = "Fan Channel")), "Lagu", "Penyanyi", 200))
        // Kanal "Topic" = audio otomatis, bukan klip.
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu", channel = "Penyanyi - Topic")), "Lagu", "Penyanyi", 200))
        // Artis salah (judul dan kanal tidak memuatnya).
        assertNull(pickMusicVideo(listOf(hit("a", "Lagu (Official Video)", channel = "Lain")), "Lagu", "Penyanyi", 200))
        // Judul lagu lain.
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu Baru (Official Video)")), "Lagu", "Penyanyi", 200))
        // Durasi terlalu jauh.
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu (Official Video)", sec = 300)), "Lagu", "Penyanyi", 200))
        // Live / remix / audio.
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu (Official Video) Live")), "Lagu", "Penyanyi", 200))
        assertNull(pickMusicVideo(listOf(hit("a", "Penyanyi - Lagu (Remix) [Official Video]")), "Lagu", "Penyanyi", 200))
        assertNull(pickMusicVideo(emptyList(), "Lagu", "Penyanyi", 200))
    }

    @Test
    fun acceptsPlainTitleFromTheArtistsOwnChannel() {
        assertEquals("mv", pickMusicVideo(listOf(hit("mv", "Penyanyi - Lagu", sec = 201)), "Lagu", "Penyanyi", 200))
    }

    @Test
    fun bannedWordIsAllowedWhenTheSongTitleItselfHasIt() {
        val hits = listOf(hit("mv", "Penyanyi - Live and Let Die (Official Video)", sec = 200))
        assertEquals("mv", pickMusicVideo(hits, "Live and Let Die", "Penyanyi", 200))
    }

    @Test
    fun finderMemoizesResultsButNotFailures() =
        runTest {
            var calls = 0
            var fail = true
            val finder =
                MusicVideoFinder(
                    search = {
                        calls++
                        if (fail) null else listOf(hit("mv", "Penyanyi - Lagu (Official Video)"))
                    },
                )
            assertNull(finder.find("Lagu", "Penyanyi", 200))
            fail = false
            assertEquals("mv", finder.find("Lagu", "Penyanyi", 200))
            assertEquals("mv", finder.find("Lagu", "Penyanyi", 200))
            assertEquals(2, calls)
        }
}
