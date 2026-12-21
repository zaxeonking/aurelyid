package com.musicverse.shared.sync

import com.musicverse.shared.animatedcover.AppleTokenProvider
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.sync.remote.AppleMusicAuth
import com.musicverse.shared.sync.remote.AppleMusicLibraryProvider
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class AppleClock(var now: Long = 1_000_000_000_000L) : Clock {
    override fun nowMs() = now
}

private class AppleSessions(var value: String? = "media-user-token=USERTOKEN") : AccountSessionStore {
    override suspend fun cookie(provider: SyncProvider) = value

    override suspend fun save(
        provider: SyncProvider,
        cookie: String,
    ) {
        value = cookie
    }

    override suspend fun clear(provider: SyncProvider) {
        value = null
    }
}

// JWT dengan payload {"iss":"AMPWebPlay","exp":4102444800} (header/tanda tangan dummy), sama dengan AnimatedCoverTest.
private const val APPLE_JWT = "eyJhbGciOiJFUzI1NiJ9.eyJpc3MiOiJBTVBXZWJQbGF5IiwiZXhwIjo0MTAyNDQ0ODAwfQ.c2ln"

private fun libraryTrackJson(
    libId: String,
    catalogId: String?,
    name: String,
    artist: String = "Penyanyi",
): String {
    val catalog = if (catalogId != null) ",\"catalogId\":\"$catalogId\"" else ""
    return """{"id":"$libId","type":"library-songs","attributes":{"name":"$name","artistName":"$artist","albumName":"Album","durationInMillis":201000,
        "playParams":{"id":"$libId","kind":"song","isLibrary":true$catalog}}}"""
}

class AppleMusicLibraryTest {
    private fun provider(
        sessions: AppleSessions = AppleSessions(),
        requests: MutableList<String> = mutableListOf(),
        handler: (String) -> Reply,
    ): AppleMusicLibraryProvider {
        val http =
            fakeApiHttp(requests) { url ->
                when {
                    url.endsWith("/us/browse") -> Reply("<script src=\"/assets/index-abc123.js\"></script>")
                    url.endsWith("/assets/index-abc123.js") -> Reply("var t=\"$APPLE_JWT\";")
                    else -> handler(url)
                }
            }
        return AppleMusicLibraryProvider(http, sessions, AppleTokenProvider(http, AppleClock()))
    }

    @Test
    fun providerKeyIsStableAndUnique() {
        assertEquals(SyncProvider.AppleMusic, SyncProvider.fromKey("applemusic"))
        assertEquals(SyncProvider.entries.size, SyncProvider.entries.map { it.key }.toSet().size)
        assertEquals("spotify", SyncProvider.Spotify.key)
        assertEquals("ytmusic", SyncProvider.YoutubeMusic.key)
    }

    @Test
    fun userTokenIsReadFromCookieHeaderOnly() {
        assertEquals("abc", AppleMusicAuth.userToken("a=1; media-user-token=abc; b=2"))
        assertNull(AppleMusicAuth.userToken("a=1; b=2"))
        assertNull(AppleMusicAuth.userToken("media-user-token="))
        assertNull(AppleMusicAuth.userToken(null))
        // Yang disimpan hanya cookie token, bukan seluruh cookie Apple.
        assertEquals("media-user-token=abc", AppleMusicAuth.sessionOf("a=1; media-user-token=abc; b=2"))
    }

    @Test
    fun libraryRowPrefersCatalogIdAndWritesBackAsSongs() {
        val row = Json.parseToJsonElement(libraryTrackJson("i.AbC", "1234", "Lagu Satu"))
        val item = AppleMusicLibraryProvider.parseTrackRow(row)!!
        assertEquals("1234", item.providerId)
        assertEquals("Lagu Satu", item.track.title)
        assertEquals(201, item.track.durationSeconds)
        assertEquals("1234", directIdOf(SyncProvider.AppleMusic, item.track))
    }

    @Test
    fun libraryOnlyRowKeepsLibraryIdAndHasNoDirectCatalogId() {
        val row = Json.parseToJsonElement(libraryTrackJson("i.OnlyMine", null, "Unggahan"))
        val item = AppleMusicLibraryProvider.parseTrackRow(row)!!
        assertEquals("i.OnlyMine", item.providerId)
        assertTrue(!item.track.externalUrl.isNullOrBlank())
        assertNull(directIdOf(SyncProvider.AppleMusic, item.track))
    }

    @Test
    fun catalogSearchRowUsesItsNumericId() {
        val row = Json.parseToJsonElement("""{"id":"987","type":"songs","attributes":{"name":"Cari","artistName":"A","playParams":{"id":"987","kind":"song"}}}""")
        assertEquals("987", AppleMusicLibraryProvider.parseTrackRow(row)!!.providerId)
    }

    @Test
    fun listPlaylistsFollowsNextAndDedupes() =
        runTest {
            val p =
                provider { url ->
                    when {
                        url.contains("offset=100") -> Reply("""{"data":[{"id":"p.2","attributes":{"name":"Dua"}},{"id":"p.1","attributes":{"name":"Satu"}}]}""")
                        url.contains("/v1/me/library/playlists") ->
                            Reply("""{"data":[{"id":"p.1","attributes":{"name":"Satu"}}],"next":"/v1/me/library/playlists?limit=100&offset=100"}""")
                        else -> Reply("{}", HttpStatusCode.NotFound)
                    }
                }
            val refs = (p.listPlaylists() as Outcome.Ok).value
            assertEquals(listOf("p.1", "p.2"), refs.map { it.id })
        }

    @Test
    fun failedPageFailsWholeListInsteadOfReturningPartial() =
        runTest {
            val p =
                provider { url ->
                    if (url.contains("offset=100")) {
                        Reply("{}", HttpStatusCode.InternalServerError)
                    } else {
                        Reply("""{"data":[{"id":"p.1","attributes":{"name":"Satu"}}],"next":"/v1/me/library/playlists?limit=100&offset=100"}""")
                    }
                }
            // Daftar sebagian akan membuat sinkron menambahkan lagu yang sebenarnya sudah ada (Apple tidak membuang duplikat).
            assertTrue(p.playlistTracks("p.1") is Outcome.Err)
            assertTrue(p.listPlaylists() is Outcome.Err)
        }

    @Test
    fun rejectedUserTokenIsAnAuthFailureAndDevTokenIsRefetchedOnce() =
        runTest {
            val requests = mutableListOf<String>()
            val p = provider(requests = requests) { Reply("{}", HttpStatusCode.Forbidden) }
            val result = p.listPlaylists()
            val error = (result as Outcome.Err).error
            assertTrue(error.isAuthFailure())
            assertEquals("http_403", p.lastErrorDetail)
            // Token pengembang diambil ulang SEKALI (2 permintaan daftar), tidak berulang tanpa batas.
            assertEquals(2, requests.count { it.contains("/v1/me/library/playlists") })
        }

    @Test
    fun noSessionMeansNoNetworkAndPermissionDenied() =
        runTest {
            val requests = mutableListOf<String>()
            val p = provider(sessions = AppleSessions(null), requests = requests) { Reply("{}") }
            assertEquals(MvError.PermissionDenied, (p.listPlaylists() as Outcome.Err).error)
            assertTrue(requests.isEmpty())
        }

    @Test
    fun albumsAndArtistsAreSupportedPodcastsAreNot() {
        val p = provider { Reply("{}") }
        assertTrue(p.supportsAlbums)
        assertTrue(p.supportsArtists)
        assertTrue(!p.supportsPodcasts)
    }

    @Test
    fun createPlaylistReturnsNewId() =
        runTest {
            val p = provider { Reply("""{"data":[{"id":"p.NEW","type":"library-playlists"}]}""") }
            val ref = (p.createPlaylist("Baru") as Outcome.Ok).value
            assertEquals("p.NEW", ref.id)
            assertEquals("Baru", ref.name)
        }

    @Test
    fun emptyAddBodyIsSuccess() =
        runTest {
            // Apple menjawab 204 tanpa isi; tidak boleh dianggap galat.
            val p = provider { Reply("") }
            assertTrue(p.addTracks("p.1", listOf("1", "2", "i.3")) is Outcome.Ok)
        }

    @Test
    fun sameSongOnAppleAndSpotifyIsNotAddedTwiceBySyncPlan() {
        // Aturan lintas layanan yang sama dengan Spotify/YouTube Music: judul + artis pertama dicocokkan (TrackMatcher).
        val local = listOf(t("Lagu Satu", "Penyanyi", isrc = "IDA000000001"))
        val appleRow = Json.parseToJsonElement(libraryTrackJson("i.x", "55", "Lagu Satu", "Penyanyi"))
        val remote = listOf(AppleMusicLibraryProvider.parseTrackRow(appleRow)!!)
        val plan = planPlaylistSync(local, remote, emptySet())
        assertTrue(plan.addToLocal.isEmpty())
        assertTrue(plan.addToRemote.isEmpty())
    }

    @Test
    fun parsesProfileFromLooseShapes() {
        val wrapped =
            Json.parseToJsonElement(
                """{"data":[{"attributes":{"name":"Budi","artwork":{"url":"https://x/{w}x{h}{c}.{f}"}}}]}""",
            )
        val a = AppleMusicLibraryProvider.parseProfile(wrapped)!!
        assertEquals("Budi", a.name)
        assertTrue(a.avatarUrl!!.startsWith("https://x/"))
        val flat = Json.parseToJsonElement("""{"displayName":" Sari ","avatar":{"url":"https://a/p.jpg"}}""")
        val b = AppleMusicLibraryProvider.parseProfile(flat)!!
        assertEquals("Sari", b.name)
        assertEquals("https://a/p.jpg", b.avatarUrl)
        assertNull(AppleMusicLibraryProvider.parseProfile(Json.parseToJsonElement("""{"data":[]}""")))
    }
}
