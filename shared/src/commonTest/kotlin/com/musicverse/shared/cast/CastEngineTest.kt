package com.musicverse.shared.cast

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.DirectDownloadHandoff
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.engine.EngineEventSink
import com.musicverse.shared.domain.player.engine.PlaybackEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"

private val device =
    RendererDevice("uuid:1", "TV", "http://192.168.1.5:1/d.xml", "http://192.168.1.5:1/ctl", AVT)

private fun audio(
    url: String = "http://192.168.1.9/song.mp3",
    direct: String? = null,
) = ResolvedAudio(
    streamUrl = url,
    source = null,
    loudnessDb = null,
    probedDurationSeconds = null,
    manualPick = false,
    handoff = direct?.let { DirectDownloadHandoff(it, null, null) },
)

/** Pemutar palsu: membalas SOAP menurut [state]/[rel]/[dur] dan mencatat nama aksi. */
private class FakeUpnp(
    var state: String = "STOPPED",
    var rel: String = "0:00:00",
    var dur: String = "0:03:00",
    var failAction: String? = null,
) : UpnpHttp {
    var offline = false
    val actions = mutableListOf<String>()
    val bodies = mutableListOf<String>()

    override suspend fun get(url: String): UpnpHttpResponse? = null

    override suspend fun post(
        url: String,
        soapAction: String,
        body: String,
    ): UpnpHttpResponse? {
        if (offline) return null
        val action = soapAction.trim('"').substringAfter('#')
        actions += action
        bodies += body
        if (action == failAction) return UpnpHttpResponse(500, "<fault/>")
        return when (action) {
            "GetTransportInfo" -> UpnpHttpResponse(200, "<CurrentTransportState>$state</CurrentTransportState>")
            "GetPositionInfo" -> UpnpHttpResponse(200, "<RelTime>$rel</RelTime><TrackDuration>$dur</TrackDuration>")
            else -> UpnpHttpResponse(200, "")
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.engine(
    http: FakeUpnp,
    events: MutableList<EngineEvent>,
): RemoteRendererEngine {
    val e = RemoteRendererEngine(backgroundScope, http, nowMs = { currentTime })
    e.sink = EngineEventSink { events += it }
    e.setDevice(device)
    return e
}

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteRendererEngineTest {
    @Test
    fun loadSetsUriPlaysAndReportsPlayingThenTime() =
        runTest {
            val http = FakeUpnp(state = "PLAYING", rel = "0:00:10")
            val events = mutableListOf<EngineEvent>()
            val e = engine(http, events)
            e.load(7, audio(), 0.0, true)
            runCurrent()
            assertEquals(listOf("SetAVTransportURI", "Play"), http.actions)
            advanceTimeBy(600)
            runCurrent()
            assertTrue(events.first() is EngineEvent.Playing)
            val time = events.filterIsInstance<EngineEvent.Time>().last()
            assertEquals(7L, time.loadId)
            assertEquals(10.0, time.positionSeconds)
            assertEquals(180.0, time.durationSeconds)
        }

    @Test
    fun setUriFailureReportsNetworkFailure() =
        runTest {
            val http = FakeUpnp(failAction = "SetAVTransportURI")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(1, audio(), 0.0, true)
            runCurrent()
            assertEquals(listOf<EngineEvent>(EngineEvent.Failed(1, PlayerErrorCode.Network)), events)
            assertFalse("Play" in http.actions)
        }

    @Test
    fun unreachableUrlReportsUnsupportedWithoutTouchingRenderer() =
        runTest {
            val http = FakeUpnp()
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(2, audio(url = "http://127.0.0.1:8123/t/abc"), 0.0, true)
            runCurrent()
            assertEquals(listOf<EngineEvent>(EngineEvent.Failed(2, PlayerErrorCode.Unsupported)), events)
            assertTrue(http.actions.isEmpty())
        }

    @Test
    fun directUrlFromHandoffBeatsLoopbackStreamUrl() {
        assertEquals("http://cdn.example/a.m4a", castableUrl(audio(url = "http://127.0.0.1:1/x", direct = "http://cdn.example/a.m4a")))
        assertNull(castableUrl(audio(url = "file:///sdcard/a.mp3")))
        assertNull(castableUrl(audio(url = "content://media/1")))
    }

    @Test
    fun externalPauseIsReportedButOwnPauseIsNot() =
        runTest {
            val http = FakeUpnp(state = "PLAYING")
            val events = mutableListOf<EngineEvent>()
            val e = engine(http, events)
            e.load(3, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            // Dijeda dari remote TV.
            http.state = "PAUSED_PLAYBACK"
            advanceTimeBy(1000)
            runCurrent()
            assertTrue(events.any { it is EngineEvent.Paused })
            events.clear()
            // Lanjut, lalu jeda dari app.
            http.state = "PLAYING"
            advanceTimeBy(1000)
            runCurrent()
            e.pause()
            runCurrent()
            http.state = "PAUSED_PLAYBACK"
            advanceTimeBy(1000)
            runCurrent()
            assertTrue("Pause" in http.actions)
            assertFalse(events.any { it is EngineEvent.Paused })
        }

    @Test
    fun stoppedNearEndMeansEndedAndStopsPolling() =
        runTest {
            val http = FakeUpnp(state = "PLAYING", rel = "0:02:59")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(4, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            http.state = "STOPPED"
            http.rel = "0:00:00" // banyak pemutar mengembalikan posisi ke 0 saat berhenti
            advanceTimeBy(1000)
            runCurrent()
            assertEquals(EngineEvent.Ended(4), events.last())
            val polls = http.actions.size
            advanceTimeBy(5000)
            runCurrent()
            assertEquals(polls, http.actions.size)
        }

    @Test
    fun stoppedMidTrackIsAnExternalPauseNotAnEnd() =
        runTest {
            val http = FakeUpnp(state = "PLAYING", rel = "0:00:30")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(5, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            http.state = "STOPPED"
            advanceTimeBy(1000)
            runCurrent()
            assertTrue(events.any { it is EngineEvent.Paused })
            assertFalse(events.any { it is EngineEvent.Ended })
        }

    @Test
    fun repeatedPollFailuresReportNetworkFailure() =
        runTest {
            val http = FakeUpnp(state = "PLAYING")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(6, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            http.offline = true
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(EngineEvent.Failed(6, PlayerErrorCode.Network), events.last())
        }

    @Test
    fun startPositionSeeksAfterPlayStarts() =
        runTest {
            val http = FakeUpnp(state = "PLAYING")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(8, audio(), 95.0, true)
            runCurrent()
            assertFalse("Seek" in http.actions)
            advanceTimeBy(600)
            runCurrent()
            assertTrue("Seek" in http.actions)
            val seekBody = http.bodies[http.actions.indexOf("Seek")]
            assertTrue("<Target>0:01:35</Target>" in seekBody)
        }

    @Test
    fun pausedStartAtPositionPlaysSeeksThenPausesWithoutReportingPlaying() =
        runTest {
            val http = FakeUpnp(state = "PLAYING")
            val events = mutableListOf<EngineEvent>()
            engine(http, events).load(9, audio(), 40.0, false)
            advanceTimeBy(600)
            runCurrent()
            assertEquals(listOf("SetAVTransportURI", "Play", "GetTransportInfo", "GetPositionInfo", "Seek", "Pause"), http.actions.take(6))
            assertFalse(events.any { it is EngineEvent.Playing })
        }

    @Test
    fun stopSilencesOldLoadAndSendsStop() =
        runTest {
            val http = FakeUpnp(state = "PLAYING")
            val events = mutableListOf<EngineEvent>()
            val e = engine(http, events)
            e.load(10, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            e.stop()
            runCurrent()
            events.clear()
            advanceTimeBy(5000)
            runCurrent()
            assertTrue(events.isEmpty())
            assertEquals("Stop", http.actions.last())
            assertNull(e.activeLoadId)
        }

    @Test
    fun livePositionExtrapolatesWhilePlaying() =
        runTest {
            val http = FakeUpnp(state = "PLAYING", rel = "0:00:10")
            val events = mutableListOf<EngineEvent>()
            val e = engine(http, events)
            e.load(11, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            val p0 = assertNotNull(e.livePositionSeconds())
            assertEquals(10.0, p0, 0.6)
        }
}

/** Mesin lokal palsu yang mencatat panggilan. */
private class FakeLocal : PlaybackEngine {
    override var sink: EngineEventSink? = null
    override var activeLoadId: Long? = null
    override val audioSessionId: Int? = 42
    val calls = mutableListOf<String>()
    var position: Double? = null

    override fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String?,
    ) {
        calls += "load:$loadId@$startAtSeconds/$autoplay"
        activeLoadId = loadId
    }

    override fun play() {
        calls += "play"
    }

    override fun pause() {
        calls += "pause"
    }

    override fun seekTo(seconds: Double) {
        calls += "seek"
    }

    override fun stop() {
        calls += "stop"
        activeLoadId = null
    }

    override fun setVolume(fraction: Float) {
        calls += "volume"
    }

    override fun setSpeed(speed: Float) {
        calls += "speed"
    }

    override fun release() {
        calls += "release"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SwitchablePlaybackEngineTest {
    private fun TestScope.build(
        http: FakeUpnp,
        local: FakeLocal,
    ): SwitchablePlaybackEngine {
        val remote = RemoteRendererEngine(backgroundScope, http, nowMs = { currentTime })
        return SwitchablePlaybackEngine(local, remote, localPosition = { local.position })
    }

    @Test
    fun withoutRendererEverythingStaysLocal() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp()
            val e = build(http, local)
            e.load(1, audio(), 0.0, true)
            e.pause()
            e.setVolume(0.5f)
            assertEquals(listOf("load:1@0.0/true", "pause", "volume"), local.calls)
            assertEquals(42, e.audioSessionId)
            assertTrue(http.actions.isEmpty())
            assertNull(e.castState.value.device)
        }

    @Test
    fun selectingRendererMovesRunningTrackAtSamePosition() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp(state = "PLAYING")
            val e = build(http, local)
            e.load(1, audio(), 0.0, true)
            local.position = 61.0
            e.selectRenderer(device)
            runCurrent()
            assertEquals("stop", local.calls.last())
            assertEquals(listOf("SetAVTransportURI", "Play"), http.actions)
            assertEquals(device, e.castState.value.device)
            assertTrue(e.castState.value.trackOnDevice)
            assertNull(e.audioSessionId)
            assertEquals(1L, e.activeLoadId)
            // Setelah mulai main, Seek ke 61 detik.
            advanceTimeBy(600)
            runCurrent()
            assertTrue("<Target>0:01:01</Target>" in http.bodies[http.actions.indexOf("Seek")])
        }

    @Test
    fun disconnectingMovesTrackBackToPhoneAtRemotePosition() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp(state = "PLAYING", rel = "0:02:00")
            val e = build(http, local)
            e.selectRenderer(device)
            e.load(2, audio(), 0.0, true)
            advanceTimeBy(600)
            runCurrent()
            local.calls.clear()
            e.selectRenderer(null)
            runCurrent()
            assertTrue(local.calls.single().startsWith("load:2@12"), local.calls.toString()) // 120 detik (+ sedikit)
            assertTrue(local.calls.single().endsWith("/true"))
            assertEquals("Stop", http.actions.last())
            assertNull(e.castState.value.device)
        }

    @Test
    fun uncastableTrackKeepsPlayingOnPhoneWhileRendererSelected() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp()
            val e = build(http, local)
            e.selectRenderer(device)
            e.load(3, audio(url = "file:///sdcard/a.mp3"), 0.0, true)
            runCurrent()
            assertEquals(listOf("load:3@0.0/true"), local.calls)
            assertTrue(http.actions.isEmpty())
            assertFalse(e.castState.value.trackOnDevice)
            e.pause()
            assertEquals("pause", local.calls.last())
        }

    @Test
    fun nextCastableTrackAfterLocalOneStopsLocalFirst() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp(state = "PLAYING")
            val e = build(http, local)
            e.selectRenderer(device)
            e.load(3, audio(url = "file:///a.mp3"), 0.0, true)
            local.calls.clear()
            e.load(4, audio(), 0.0, true)
            runCurrent()
            assertEquals(listOf("stop"), local.calls)
            assertEquals("SetAVTransportURI", http.actions.first())
            assertTrue(e.castState.value.trackOnDevice)
        }

    @Test
    fun remoteFailureFallsBackToPhoneAndKeepsPlayingState() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp(failAction = "SetAVTransportURI")
            val e = build(http, local)
            val events = mutableListOf<EngineEvent>()
            e.sink = EngineEventSink { events += it }
            e.selectRenderer(device)
            e.load(5, audio(), 0.0, true)
            runCurrent()
            assertNull(e.castState.value.device)
            assertEquals("TV", e.castState.value.fellBackFrom)
            assertEquals("load:5@0.0/true", local.calls.last())
            // Kegagalan tidak diteruskan ke coordinator (pemutaran sudah pulih di ponsel).
            assertTrue(events.none { it is EngineEvent.Failed })
        }

    @Test
    fun crossfadeAndPreloadOnlyWhileOnPhone() =
        runTest {
            val local = FakeLocal()
            val e = build(FakeUpnp(), local)
            e.selectRenderer(device)
            e.preloadNext(audio(), "k")
            e.armCrossfade(500)
            assertFalse(e.supportsCrossfade)
            assertTrue(local.calls.isEmpty())
        }

    @Test
    fun selectingSameRendererTwiceIsNoOp() =
        runTest {
            val local = FakeLocal()
            val http = FakeUpnp(state = "PLAYING")
            val e = build(http, local)
            e.load(1, audio(), 0.0, true)
            e.selectRenderer(device)
            runCurrent()
            val n = http.actions.size
            e.selectRenderer(device.copy())
            runCurrent()
            assertEquals(n, http.actions.size)
        }
}
