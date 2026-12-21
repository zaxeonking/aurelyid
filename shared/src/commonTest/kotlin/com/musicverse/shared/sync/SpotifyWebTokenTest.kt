package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.sync.remote.SpotifyAutoTokenSource
import com.musicverse.shared.sync.remote.SpotifyWebRefresher
import com.musicverse.shared.sync.remote.SpotifyWebSession
import com.musicverse.shared.sync.remote.WebRefreshOutcome
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class WebClock(var now: Long) : Clock {
    override fun nowMs() = now
}

private class WebSessions(var value: String? = null) : AccountSessionStore {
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

private class FakeOfficial(
    private val result: Outcome<String, MvError>,
) : SpotifyTokenSource {
    var calls = 0

    override suspend fun accessToken(): Outcome<String, MvError> {
        calls++
        return result
    }
}

private const val TOKEN = "BQD-token-palsu-0123456789abcdef"
private const val NEW_TOKEN = "BQD-token-baru-0123456789abcdef"

private class FakeRefresher(
    private val outcome: WebRefreshOutcome,
    private val waitMs: Long = 0L,
) : SpotifyWebRefresher {
    var calls = 0

    override suspend fun refresh(): WebRefreshOutcome {
        calls++
        if (waitMs > 0) delay(waitMs)
        return outcome
    }
}

class SpotifyWebTokenTest {
    private fun payload(
        token: String = TOKEN,
        anonymous: Boolean? = false,
        expires: Long? = 4_000_000L,
    ) = buildString {
        append("{\"clientId\":\"x\"")
        if (anonymous != null) append(",\"isAnonymous\":$anonymous")
        append(",\"accessToken\":\"$token\"")
        if (expires != null) append(",\"accessTokenExpirationTimestampMs\":$expires")
        append("}")
    }

    @Test
    fun payloadSah_dibaca() {
        val t = SpotifyWebSession.parseTokenPayload(payload(), nowMs = 1_000L)
        assertNotNull(t)
        assertEquals(TOKEN, t.access)
        assertEquals(4_000_000L, t.expiresAtMs)
    }

    @Test
    fun sesiAnonim_ditolak() {
        assertNull(SpotifyWebSession.parseTokenPayload(payload(anonymous = true), 1_000L))
    }

    @Test
    fun tanpaKedaluwarsa_memakaiUmurCadangan() {
        val t = SpotifyWebSession.parseTokenPayload(payload(expires = null), nowMs = 1_000L)
        assertNotNull(t)
        assertEquals(1_000L + 50 * 60_000L, t.expiresAtMs)
    }

    @Test
    fun rusak_ditolak() {
        assertNull(SpotifyWebSession.parseTokenPayload("bukan json", 1L))
        assertNull(SpotifyWebSession.parseTokenPayload("{\"foo\":1}", 1L))
        assertNull(SpotifyWebSession.parseTokenPayload(payload(token = "pendek"), 1L))
        assertNull(SpotifyWebSession.parseTokenPayload(payload(token = "ada spasi di dalam token-nya ya"), 1L))
        assertNull(SpotifyWebSession.parseTokenPayload(payload(expires = 500L), nowMs = 1_000L))
        assertNull(SpotifyWebSession.parseTokenPayload(payload(expires = 1_030L), nowMs = 1_000L)) // < selisih aman
        assertNull(SpotifyWebSession.parseTokenPayload("x".repeat(20_000), 1L))
    }

    @Test
    fun sumberToken_sesiWebHidup_tanpaMenyentuhJalurResmi() =
        runTest {
            val sessions = WebSessions()
            val clock = WebClock(1_000L)
            SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(), 1_000L)!!)
            val official = FakeOfficial(Outcome.Ok("resmi"))
            val source = SpotifyAutoTokenSource(official, sessions, clock)
            assertEquals(Outcome.Ok(TOKEN), source.accessToken())
            assertEquals(0, official.calls)
        }

    @Test
    fun sumberToken_sesiWebHabis_mintaMasukLagi_tanpaMenghapus() =
        runTest {
            val sessions = WebSessions()
            val clock = WebClock(1_000L)
            SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(), 1_000L)!!)
            clock.now = 4_000_000L
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock)
            assertEquals(Outcome.Err(MvError.PermissionDenied), source.accessToken())
            assertTrue(sessions.value != null)
            assertTrue(SpotifyWebSession.isExpiredWeb(sessions.value!!, clock.now))
        }

    @Test
    fun sumberToken_sesiResmi_diserahkanKeJalurResmi() =
        runTest {
            val sessions = WebSessions("{\"a\":\"x\",\"r\":\"y\",\"e\":1}")
            val official = FakeOfficial(Outcome.Ok("resmi"))
            val source = SpotifyAutoTokenSource(official, sessions, WebClock(1_000L))
            assertEquals(Outcome.Ok("resmi"), source.accessToken())
            assertEquals(1, official.calls)
            assertFalse(SpotifyWebSession.isWebSession(sessions.value!!))
            assertFalse(SpotifyWebSession.isExpiredWeb(sessions.value!!, 9_999_999_999L))
        }

    @Test
    fun belumMasuk_ditolak() =
        runTest {
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), WebSessions(null), WebClock(1L))
            assertEquals(Outcome.Err(MvError.PermissionDenied), source.accessToken())
        }

    private fun newPayload() = payload(token = NEW_TOKEN, expires = 9_000_000L)

    /** Sesi web yang sudah habis pada jam 4_000_000. */
    private suspend fun expiredSession(): Pair<WebSessions, WebClock> {
        val sessions = WebSessions()
        SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(), 1_000L)!!)
        return sessions to WebClock(4_000_000L)
    }

    @Test
    fun anonim_dikenali() {
        assertTrue(SpotifyWebSession.isAnonymousPayload(payload(anonymous = true)))
        assertFalse(SpotifyWebSession.isAnonymousPayload(payload()))
        assertFalse(SpotifyWebSession.isAnonymousPayload("bukan json"))
    }

    @Test
    fun penyegar_tokenHidup_tidakDipanggil() =
        runTest {
            val sessions = WebSessions()
            SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(), 1_000L)!!)
            val refresher = FakeRefresher(WebRefreshOutcome.Token(newPayload()))
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, WebClock(1_000L), refresher)
            assertEquals(Outcome.Ok(TOKEN), source.accessToken())
            assertEquals(0, refresher.calls)
        }

    @Test
    fun penyegar_tokenHabis_diganti_dan_disimpan() =
        runTest {
            val (sessions, clock) = expiredSession()
            val official = FakeOfficial(Outcome.Ok("resmi"))
            val refresher = FakeRefresher(WebRefreshOutcome.Token(newPayload()))
            val source = SpotifyAutoTokenSource(official, sessions, clock, refresher)
            assertEquals(Outcome.Ok(NEW_TOKEN), source.accessToken())
            assertEquals(1, refresher.calls)
            assertEquals(0, official.calls)
            assertFalse(SpotifyWebSession.isExpiredWeb(sessions.value!!, clock.now)) // tersimpan: panggilan berikut tanpa penyegar
            assertEquals(Outcome.Ok(NEW_TOKEN), source.accessToken())
            assertEquals(1, refresher.calls)
        }

    @Test
    fun ditolak401_tokenDitandaiHabis_laluDisegarkanDiam2() =
        runTest {
            val sessions = WebSessions()
            val clock = WebClock(1_000L)
            SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(), 1_000L)!!)
            val refresher = FakeRefresher(WebRefreshOutcome.Token(newPayload()))
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, refresher)
            assertEquals(Outcome.Ok(TOKEN), source.accessToken()) // jam lokal: masih hidup
            source.rejected(TOKEN) // tetapi layanan menolaknya (401)
            assertEquals(Outcome.Ok(NEW_TOKEN), source.accessToken())
            assertEquals(1, refresher.calls)
        }

    @Test
    fun ditolak401_tokenLain_tidakMenandaiTokenBaruHabis() =
        runTest {
            val sessions = WebSessions()
            val clock = WebClock(1_000L)
            SpotifyWebSession.save(sessions, SpotifyWebSession.parseTokenPayload(payload(token = NEW_TOKEN, expires = 9_000_000L), 1_000L)!!)
            val refresher = FakeRefresher(WebRefreshOutcome.Token(newPayload()))
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, refresher)
            source.rejected(TOKEN) // laporan terlambat soal token lama: yang baru tidak boleh dibuang
            assertEquals(Outcome.Ok(NEW_TOKEN), source.accessToken())
            assertEquals(0, refresher.calls)
        }

    @Test
    fun penyegar_cookieMati_mintaMasukLagi_sesiTidakDihapus() =
        runTest {
            val (sessions, clock) = expiredSession()
            val before = sessions.value
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, FakeRefresher(WebRefreshOutcome.SessionGone))
            assertEquals(Outcome.Err(MvError.PermissionDenied), source.accessToken())
            assertEquals(before, sessions.value)
        }

    @Test
    fun penyegar_belumBerhasil_galatSementara_bukanMasukLagi() =
        runTest {
            val (sessions, clock) = expiredSession()
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, FakeRefresher(WebRefreshOutcome.Unavailable))
            assertEquals(Outcome.Err(MvError.Network(timedOut = true)), source.accessToken())
        }

    @Test
    fun penyegar_payloadTakLayak_ditolak_sesiLamaTetap() =
        runTest {
            val (sessions, clock) = expiredSession()
            val before = sessions.value
            val bad = FakeRefresher(WebRefreshOutcome.Token(payload(anonymous = true)))
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, bad)
            assertEquals(Outcome.Err(MvError.Network(timedOut = false)), source.accessToken())
            assertEquals(before, sessions.value)
        }

    @Test
    fun penyegar_duaPemanggilBersamaan_satuPenyegaran() =
        runTest {
            val (sessions, clock) = expiredSession()
            val refresher = FakeRefresher(WebRefreshOutcome.Token(newPayload()), waitMs = 100L)
            val source = SpotifyAutoTokenSource(FakeOfficial(Outcome.Ok("resmi")), sessions, clock, refresher)
            val results = listOf(async { source.accessToken() }, async { source.accessToken() }).awaitAll()
            assertEquals(listOf(Outcome.Ok(NEW_TOKEN), Outcome.Ok(NEW_TOKEN)), results)
            assertEquals(1, refresher.calls)
        }
}
