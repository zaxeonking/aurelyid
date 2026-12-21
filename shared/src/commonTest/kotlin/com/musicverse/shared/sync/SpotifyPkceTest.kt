package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.sync.remote.PkceCrypto
import com.musicverse.shared.sync.remote.SPOTIFY_CLIENT_ID_KEY
import com.musicverse.shared.sync.remote.SpotifyCallback
import com.musicverse.shared.sync.remote.SpotifyPkce
import com.musicverse.shared.sync.remote.SpotifyPkceTokenSource
import com.musicverse.shared.sync.remote.SpotifyTokens
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CLIENT_ID = "0123456789abcdef0123456789abcdef"

private class FixedCrypto : PkceCrypto {
    override fun newVerifier() = "verifier-123"

    override fun challengeS256(verifier: String) = "challenge-of-$verifier"

    override fun newState() = "state-xyz"
}

private class MemorySessions : AccountSessionStore {
    val map = HashMap<SyncProvider, String>()

    override suspend fun cookie(provider: SyncProvider) = map[provider]

    override suspend fun save(
        provider: SyncProvider,
        cookie: String,
    ) {
        map[provider] = cookie
    }

    override suspend fun clear(provider: SyncProvider) {
        map.remove(provider)
    }
}

private class MutableClock(
    var now: Long,
) : Clock {
    override fun nowMs() = now
}

class SpotifyPkceTest {
    @Test
    fun clientIdHarus32HeksaHurufKecil() {
        assertTrue(SpotifyPkce.isValidClientId(CLIENT_ID))
        assertFalse(SpotifyPkce.isValidClientId(CLIENT_ID.uppercase()))
        assertFalse(SpotifyPkce.isValidClientId(CLIENT_ID.dropLast(1)))
        assertFalse(SpotifyPkce.isValidClientId(""))
    }

    @Test
    fun alamatOtorisasiMemuatPkceStateDanIzinMinimum() {
        val req = SpotifyPkce.begin(CLIENT_ID, FixedCrypto())
        assertEquals("verifier-123", req.verifier)
        assertEquals("state-xyz", req.state)
        assertTrue(req.url.startsWith("https://accounts.spotify.com/authorize?response_type=code"))
        assertTrue(req.url.contains("client_id=$CLIENT_ID"))
        assertTrue(req.url.contains("code_challenge_method=S256"))
        assertTrue(req.url.contains("code_challenge=challenge-of-verifier-123"))
        assertTrue(req.url.contains("state=state-xyz"))
        assertTrue(req.url.contains("redirect_uri=musicverse"), "redirect_uri harus tersandi")
        // Verifier TIDAK boleh ikut ke alamat (hanya challenge).
        assertFalse(req.url.contains("verifier-123"))
        // Hanya izin baca/tambah playlist; tidak ada izin akun, ikuti, atau pustaka.
        assertTrue(req.url.contains("playlist-modify-private"))
        assertFalse(req.url.contains("user-"))
        assertFalse(req.url.contains("library"))
    }

    @Test
    fun callbackKodeDenganStateCocok() {
        val r = SpotifyPkce.parseCallback("musicverse://spotify-callback?code=AbC%2Fxyz&state=s1", "s1")
        assertEquals(SpotifyCallback.Code("AbC/xyz"), r)
    }

    @Test
    fun callbackStateBedaDiabaikan() {
        assertEquals(SpotifyCallback.StateMismatch, SpotifyPkce.parseCallback("musicverse://spotify-callback?code=c&state=lain", "s1"))
        assertEquals(SpotifyCallback.StateMismatch, SpotifyPkce.parseCallback("musicverse://spotify-callback?code=c", "s1"))
    }

    @Test
    fun callbackDitolakDanBukanCallback() {
        assertEquals(
            SpotifyCallback.Denied("access_denied"),
            SpotifyPkce.parseCallback("musicverse://spotify-callback?error=access_denied&state=s1", "s1"),
        )
        assertEquals(SpotifyCallback.NotACallback, SpotifyPkce.parseCallback("https://accounts.spotify.com/login", "s1"))
        // Skema musicverse lain (tautan dalam) bukan callback.
        assertEquals(SpotifyCallback.NotACallback, SpotifyPkce.parseCallback("musicverse://library", "s1"))
    }

    @Test
    fun tokenTersimpanBolakBalik() {
        val t = SpotifyTokens("acc", "ref", 12345L)
        assertEquals(t, SpotifyTokens.decode(t.encode()))
        assertNull(SpotifyTokens.decode("bukan json"))
        assertNull(SpotifyTokens.decode("""{"a":"x"}"""))
    }

    // --- sumber token ---

    private suspend fun source(
        sessions: MemorySessions,
        clock: MutableClock,
        withClientId: Boolean = true,
        reply: (Map<String, String>) -> Pair<HttpStatusCode, String>,
        seen: MutableList<Map<String, String>> = ArrayList(),
    ): SpotifyPkceTokenSource {
        val kv = InMemoryKeyValueStore()
        if (withClientId) kv.set(SPOTIFY_CLIENT_ID_KEY, CLIENT_ID)
        val http =
            ApiHttp(
                HttpClient(
                    MockEngine { request ->
                        val text = (request.body as? io.ktor.http.content.OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                        val form = text.split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') }
                        seen += form
                        val (status, body) = reply(form)
                        respond(content = body, status = status)
                    },
                ),
            )
        return SpotifyPkceTokenSource(http, sessions, kv, clock)
    }

    @Test
    fun tokenMasihBerlakuTidakMemanggilJaringan() =
        runTest {
            val sessions = MemorySessions().apply { map[SyncProvider.Spotify] = SpotifyTokens("tokA", "ref", 10_000_000L).encode() }
            val seen = ArrayList<Map<String, String>>()
            val src = source(sessions, MutableClock(1_000L), reply = { HttpStatusCode.OK to "{}" }, seen = seen)
            assertEquals(Outcome.Ok("tokA"), src.accessToken())
            assertTrue(seen.isEmpty())
        }

    @Test
    fun tokenHampirHabisDisegarkanDanRefreshLamaDipakaiBilaTidakAdaYangBaru() =
        runTest {
            val sessions = MemorySessions().apply { map[SyncProvider.Spotify] = SpotifyTokens("old", "ref-lama", 100_000L).encode() }
            val seen = ArrayList<Map<String, String>>()
            val src =
                source(
                    sessions,
                    MutableClock(90_000L), // < 60 dtk sebelum habis -> segarkan
                    reply = { HttpStatusCode.OK to """{"access_token":"baru","expires_in":3600}""" },
                    seen = seen,
                )
            assertEquals(Outcome.Ok("baru"), src.accessToken())
            assertEquals("refresh_token", seen.single()["grant_type"])
            assertEquals("ref-lama", seen.single()["refresh_token"])
            val stored = SpotifyTokens.decode(sessions.map.getValue(SyncProvider.Spotify))!!
            assertEquals("ref-lama", stored.refresh) // refresh lama dipertahankan
            assertEquals(90_000L + 3_600_000L, stored.expiresAtMs)
        }

    @Test
    fun refreshDicabutMenghapusSesiDanMintaMasukLagi() =
        runTest {
            val sessions = MemorySessions().apply { map[SyncProvider.Spotify] = SpotifyTokens("old", "ref", 0L).encode() }
            val src = source(sessions, MutableClock(10L), reply = { HttpStatusCode.BadRequest to """{"error":"invalid_grant"}""" })
            assertEquals(Outcome.Err(MvError.PermissionDenied), src.accessToken())
            assertNull(sessions.map[SyncProvider.Spotify])
        }

    @Test
    fun gangguanJaringanTidakMenghapusSesi() =
        runTest {
            val sessions = MemorySessions().apply { map[SyncProvider.Spotify] = SpotifyTokens("old", "ref", 0L).encode() }
            val src = source(sessions, MutableClock(10L), reply = { HttpStatusCode.InternalServerError to "" })
            val r = src.accessToken()
            assertIs<Outcome.Err<MvError>>(r)
            assertEquals(MvError.BadResponse("http_500"), r.error)
            assertTrue(sessions.map.containsKey(SyncProvider.Spotify))
        }

    @Test
    fun belumMasukAtauTanpaClientIdMintaMasuk() =
        runTest {
            val none = source(MemorySessions(), MutableClock(0L), reply = { HttpStatusCode.OK to "{}" })
            assertEquals(Outcome.Err(MvError.PermissionDenied), none.accessToken())
            val sessions = MemorySessions().apply { map[SyncProvider.Spotify] = SpotifyTokens("a", "r", 0L).encode() }
            val noId = source(sessions, MutableClock(10L), withClientId = false, reply = { HttpStatusCode.OK to "{}" })
            assertEquals(Outcome.Err(MvError.PermissionDenied), noId.accessToken())
        }

    @Test
    fun tukarKodeMenyimpanTokenDanMengirimVerifier() =
        runTest {
            val sessions = MemorySessions()
            val seen = ArrayList<Map<String, String>>()
            val src =
                source(
                    sessions,
                    MutableClock(1_000L),
                    reply = { HttpStatusCode.OK to """{"access_token":"A","refresh_token":"R","expires_in":100}""" },
                    seen = seen,
                )
            assertEquals(Outcome.Ok(Unit), src.exchange("kode", "verif"))
            val form = seen.single()
            assertEquals("authorization_code", form["grant_type"])
            assertEquals("verif", form["code_verifier"])
            assertEquals(CLIENT_ID, form["client_id"])
            assertEquals(SpotifyTokens("A", "R", 1_000L + 100_000L), SpotifyTokens.decode(sessions.map.getValue(SyncProvider.Spotify)))
        }
}
