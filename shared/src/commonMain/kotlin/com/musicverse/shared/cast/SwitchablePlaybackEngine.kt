package com.musicverse.shared.cast

import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.engine.EngineEventSink
import com.musicverse.shared.domain.player.engine.PlaybackEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Keadaan "putar di perangkat lain" untuk UI.
 * [device] = pemutar terpilih. [trackOnDevice] = false bila lagu sekarang tak bisa dikirim (berkas lokal, alamat proxy)
 * sehingga tetap berbunyi di ponsel. [fellBackFrom] = nama pemutar yang tak terjangkau, lalu pemutaran kembali ke ponsel.
 */
data class CastState(
    val device: RendererDevice? = null,
    val trackOnDevice: Boolean = true,
    val fellBackFrom: String? = null,
)

/**
 * Satu [PlaybackEngine] untuk coordinator, di baliknya dua mesin: [local] (ponsel) dan [remote] (UPnP). Memilih
 * pemutar memindahkan lagu yang sedang jalan ke mesin tujuan di posisi yang sama; memutus memindahkannya kembali.
 * Lagu yang tak bisa dikirim ([castableUrl] null) tetap diputar lokal selama pemutar terpilih. Bila pemutar jauh
 * gagal (mati, di luar jaringan), pemutaran otomatis kembali ke ponsel. Semua pemanggilan di thread utama.
 */
class SwitchablePlaybackEngine(
    private val local: PlaybackEngine,
    private val remote: RemoteRendererEngine,
    private val localPosition: () -> Double?,
) : PlaybackEngine {
    private val stateFlow = MutableStateFlow(CastState())

    val castState: StateFlow<CastState> = stateFlow

    private var selected: RendererDevice? = null
    private var onRemote = false

    private var lastLoadId: Long? = null
    private var lastAudio: ResolvedAudio? = null
    private var lastCacheKey: String? = null
    private var playing = false

    private var outer: EngineEventSink? = null

    override var sink: EngineEventSink?
        get() = outer
        set(value) {
            outer = value
            local.sink = value?.let { target -> EngineEventSink { event -> observe(event, target) } }
            remote.sink = value?.let { target -> EngineEventSink { event -> observeRemote(event, target) } }
        }

    override val activeLoadId: Long? get() = if (onRemote) remote.activeLoadId else local.activeLoadId

    override val audioSessionId: Int? get() = if (onRemote) null else local.audioSessionId

    override val supportsCrossfade: Boolean get() = selected == null && local.supportsCrossfade

    /** Posisi terkini dari mesin yang memegang lagu (untuk bilah seek dan catatan putar). */
    fun livePositionSeconds(): Double? = if (onRemote) remote.livePositionSeconds() else localPosition()

    /** Pindahkan pemutaran ke [device]; null = kembali ke ponsel. Memilih pemutar yang sudah aktif tidak berbuat apa-apa. */
    fun selectRenderer(device: RendererDevice?) {
        if (device?.id == selected?.id) return
        switchTo(device, fellBackFrom = null)
    }

    // ---------------------------------------------------------------- PlaybackEngine

    override fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String?,
    ) {
        lastLoadId = loadId
        lastAudio = audio
        lastCacheKey = cacheKey
        playing = autoplay
        val toRemote = selected != null && castableUrl(audio) != null
        if (toRemote) {
            if (!onRemote) local.stop()
            remote.load(loadId, audio, startAtSeconds, autoplay, cacheKey)
        } else {
            if (onRemote) remote.stop()
            local.load(loadId, audio, startAtSeconds, autoplay, cacheKey)
        }
        onRemote = toRemote
        publish()
    }

    override fun play() {
        playing = true
        if (onRemote) remote.play() else local.play()
    }

    override fun pause() {
        playing = false
        if (onRemote) remote.pause() else local.pause()
    }

    override fun seekTo(seconds: Double) {
        if (onRemote) remote.seekTo(seconds) else local.seekTo(seconds)
    }

    override fun stop() {
        playing = false
        lastLoadId = null
        lastAudio = null
        if (onRemote) remote.stop() else local.stop()
        onRemote = false
        publish()
    }

    override fun setVolume(fraction: Float) = local.setVolume(fraction)

    override fun setSpeed(speed: Float) = local.setSpeed(speed)

    override fun setSkipSilence(enabled: Boolean) = local.setSkipSilence(enabled)

    override fun preloadNext(
        audio: ResolvedAudio,
        cacheKey: String?,
    ) {
        if (selected == null) local.preloadNext(audio, cacheKey)
    }

    override fun armCrossfade(durationMs: Long) {
        if (selected == null) local.armCrossfade(durationMs)
    }

    override fun autoPlan() = if (selected == null) local.autoPlan() else null

    override fun armCurve(curve: com.musicverse.shared.crossmix.FadeCurve) {
        if (selected == null) local.armCurve(curve)
    }

    override fun release() {
        local.release()
        remote.release()
    }

    // ---------------------------------------------------------------- dalam

    private fun observe(
        event: EngineEvent,
        target: EngineEventSink,
    ) {
        when (event) {
            is EngineEvent.Playing -> playing = true
            is EngineEvent.Paused, is EngineEvent.Ended, is EngineEvent.Failed -> playing = false
            else -> Unit
        }
        target.onEvent(event)
    }

    private fun observeRemote(
        event: EngineEvent,
        target: EngineEventSink,
    ) {
        if (event is EngineEvent.Failed && onRemote && event.loadId == lastLoadId && selected != null) {
            // Pemutar jauh gagal: lanjutkan di ponsel dari posisi terakhir, jangan biarkan pemutaran macet.
            val name = selected?.name
            switchTo(null, fellBackFrom = name)
            return
        }
        observe(event, target)
    }

    private fun switchTo(
        device: RendererDevice?,
        fellBackFrom: String?,
    ) {
        val holdsLoad = activeLoadId != null
        val wasPlaying = playing
        val position = if (onRemote) remote.livePositionSeconds() else localPosition()
        val audio = lastAudio
        val id = lastLoadId
        val key = lastCacheKey
        if (onRemote) {
            remote.stop()
        } else if (device != null && holdsLoad && audio != null && castableUrl(audio) != null) {
            local.stop()
        }
        selected = device
        remote.setDevice(device)
        if (holdsLoad && audio != null && id != null) {
            val toRemote = device != null && castableUrl(audio) != null
            val at = position ?: 0.0
            // Sudah di ponsel dan tetap di ponsel (lagu tak bisa dikirim): jangan muat ulang.
            if (toRemote) {
                remote.load(id, audio, at, wasPlaying, key)
            } else if (onRemote) {
                local.load(id, audio, at, wasPlaying, key)
            }
            onRemote = toRemote
        } else {
            onRemote = false
        }
        publish(fellBackFrom)
    }

    private fun publish(fellBackFrom: String? = null) {
        val audio = lastAudio
        val onDevice = selected == null || audio == null || onRemote
        val keepNotice = fellBackFrom ?: stateFlow.value.fellBackFrom?.takeIf { selected == null }
        stateFlow.value = CastState(selected, onDevice, keepNotice)
    }
}
