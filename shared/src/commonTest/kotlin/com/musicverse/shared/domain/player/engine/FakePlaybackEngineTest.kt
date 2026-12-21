package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.audio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakePlaybackEngineTest {
    private val got = mutableListOf<EngineEvent>()
    private val engine = FakePlaybackEngine().also { e -> e.sink = EngineEventSink { got += it } }

    @Test
    fun `peristiwa distempel loadId muatan aktif`() {
        engine.load(7, audio(), 12.5, autoplay = true)
        engine.emitPlaying()
        engine.emitTime(1.0)
        engine.emitFailed(PlayerErrorCode.Network)
        assertEquals(listOf(7L, 7L, 7L), got.map { it.loadId })
        assertEquals(EngineEvent.Failed(7, PlayerErrorCode.Network), got.last())
    }

    @Test
    fun `muatan baru mengganti loadId`() {
        engine.load(1, audio(), 0.0, true)
        engine.load(2, audio(), 0.0, true)
        engine.emitWaiting()
        assertEquals(listOf<EngineEvent>(EngineEvent.Waiting(2)), got)
    }

    @Test
    fun `setelah stop tidak ada laporan dan sesi audio hilang`() {
        engine.load(1, audio(), 0.0, true)
        assertEquals(1, engine.audioSessionId)
        engine.stop()
        engine.emitPlaying()
        engine.emitEnded()
        assertTrue(got.isEmpty())
        assertNull(engine.activeLoadId)
        assertNull(engine.audioSessionId)
    }

    @Test
    fun `tanpa muatan tidak ada laporan`() {
        engine.emitPausedExternally()
        assertTrue(got.isEmpty())
    }

    @Test
    fun `emitStale membawa loadId lama apa adanya`() {
        engine.load(5, audio(), 0.0, true)
        engine.emitStale(4)
        assertEquals(listOf<EngineEvent>(EngineEvent.Playing(4)), got)
    }

    @Test
    fun `volume dijepit dan panggilan tercatat berurutan`() {
        engine.load(1, audio(), 3.0, autoplay = false)
        engine.setVolume(1.7f)
        engine.setVolume(-1f)
        engine.seekTo(9.0)
        engine.pause()
        assertEquals(0f, engine.volume)
        assertEquals(
            listOf(
                EngineCall.Load(1, audio(), 3.0, false),
                EngineCall.Volume(1f),
                EngineCall.Volume(0f),
                EngineCall.Seek(9.0),
                EngineCall.Pause,
            ),
            engine.calls,
        )
    }

    @Test
    fun `release membuang sink`() {
        engine.load(1, audio(), 0.0, true)
        engine.release()
        engine.emitPlaying()
        assertTrue(got.isEmpty())
        assertEquals(EngineCall.Release, engine.calls.last())
    }
}
