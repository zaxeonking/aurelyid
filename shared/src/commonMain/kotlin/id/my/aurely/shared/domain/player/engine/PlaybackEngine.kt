package id.my.aurely.shared.domain.player.engine

import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.player.EngineEvent

fun interface EngineEventSink {
    fun onEvent(event: EngineEvent)
}

interface PlaybackEngine {
    var sink: EngineEventSink?

    val activeLoadId: Long?

    val audioSessionId: Int?

    fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String? = null,
    )

    fun play()

    fun pause()

    fun seekTo(seconds: Double)

    fun stop()

    fun setVolume(fraction: Float)

    fun setSpeed(speed: Float)

    fun setSkipSilence(enabled: Boolean) = Unit

    fun release()

    val supportsCrossfade: Boolean get() = false

    fun warmNext(
        audio: ResolvedAudio,
        cacheKey: String,
    ) = Unit

    fun preloadNext(
        audio: ResolvedAudio,
        cacheKey: String?,
    ) = Unit

    fun armCrossfade(durationMs: Long) = Unit

    fun autoPlan(): id.my.aurely.shared.crossmix.TransitionPlan? = null

    fun armCurve(curve: id.my.aurely.shared.crossmix.FadeCurve) = Unit
}
