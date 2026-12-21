package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent

/** Panggilan yang diterima [FakePlaybackEngine], berurutan. */
sealed interface EngineCall {
    data class Load(
        val loadId: Long,
        val audio: ResolvedAudio,
        val startAtSeconds: Double,
        val autoplay: Boolean,
        val cacheKey: String? = null,
    ) : EngineCall

    data object Play : EngineCall

    data object Pause : EngineCall

    data class Seek(
        val seconds: Double,
    ) : EngineCall

    data object Stop : EngineCall

    data class Volume(
        val fraction: Float,
    ) : EngineCall

    data class Speed(
        val speed: Float,
    ) : EngineCall

    data object Release : EngineCall
}

/**
 * Mesin palsu untuk tes (Fase 12, 12.1). Hanya mencatat panggilan dan memberi pemicu peristiwa yang DISTEMPEL
 * `loadId` aktif sesuai kontrak [PlaybackEngine]. Tidak mensimulasikan waktu atau buffering sendiri: tes yang
 * memicu `emit*` secara eksplisit.
 */
class FakePlaybackEngine : PlaybackEngine {
    override var sink: EngineEventSink? = null
    override var activeLoadId: Long? = null
        private set
    override var audioSessionId: Int? = null
        private set

    val calls = mutableListOf<EngineCall>()
    var volume: Float = 1f
        private set

    /** Tes mengaktifkan untuk menguji jalur crossfade runner; bawaan = mesin tanpa pemain kedua. */
    override var supportsCrossfade: Boolean = false

    val preloads = mutableListOf<Pair<ResolvedAudio, String?>>()
    val armed = mutableListOf<Long>()

    override fun preloadNext(
        audio: ResolvedAudio,
        cacheKey: String?,
    ) {
        preloads += audio to cacheKey
    }

    override fun armCrossfade(durationMs: Long) {
        armed += durationMs
    }

    /** Nilai `audioSessionId` yang dipakai setelah [load] (tes bisa mengubahnya). */
    var sessionIdOnLoad: Int? = 1

    override fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String?,
    ) {
        calls += EngineCall.Load(loadId, audio, startAtSeconds, autoplay, cacheKey)
        activeLoadId = loadId
        audioSessionId = sessionIdOnLoad
    }

    override fun play() {
        calls += EngineCall.Play
    }

    override fun pause() {
        calls += EngineCall.Pause
    }

    override fun seekTo(seconds: Double) {
        calls += EngineCall.Seek(seconds)
    }

    override fun stop() {
        calls += EngineCall.Stop
        activeLoadId = null
        audioSessionId = null
    }

    override fun setVolume(fraction: Float) {
        volume = fraction.coerceIn(0f, 1f)
        calls += EngineCall.Volume(volume)
    }

    var speed: Float = 1f
        private set

    override fun setSpeed(speed: Float) {
        this.speed = speed.coerceIn(0.5f, 2f)
        calls += EngineCall.Speed(this.speed)
    }

    override fun release() {
        calls += EngineCall.Release
        activeLoadId = null
        audioSessionId = null
        sink = null
    }

    // --- Pemicu peristiwa: no-op bila tidak ada muatan aktif (sesuai kontrak butir 1). ---

    fun emitPlaying() = emit { EngineEvent.Playing(it) }

    fun emitWaiting() = emit { EngineEvent.Waiting(it) }

    fun emitPausedExternally() = emit { EngineEvent.Paused(it) }

    fun emitEnded() = emit { EngineEvent.Ended(it) }

    fun emitFailed(code: PlayerErrorCode) = emit { EngineEvent.Failed(it, code) }

    fun emitTime(
        positionSeconds: Double,
        durationSeconds: Double? = 200.0,
        seekable: Boolean = true,
    ) = emit { EngineEvent.Time(it, positionSeconds, durationSeconds, seekable) }

    /** Laporan dengan `loadId` lain: untuk menguji bahwa penerima mengabaikan muatan basi. */
    fun emitStale(
        loadId: Long,
        build: (Long) -> EngineEvent = { EngineEvent.Playing(it) },
    ) {
        sink?.onEvent(build(loadId))
    }

    private inline fun emit(build: (Long) -> EngineEvent) {
        val id = activeLoadId ?: return
        sink?.onEvent(build(id))
    }
}
