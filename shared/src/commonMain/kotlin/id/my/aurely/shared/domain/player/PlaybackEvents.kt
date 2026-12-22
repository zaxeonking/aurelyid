package id.my.aurely.shared.domain.player

import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.track.Track

sealed interface PlayerEvent

sealed interface UserAction : PlayerEvent {
    data class PlayQueue(
        val queue: List<Track>,
        val index: Int,
        val startAtSeconds: Double = 0.0,
    ) : UserAction

    data class PlayQueueItem(
        val index: Int,
    ) : UserAction

    data object Pause : UserAction

    data object Resume : UserAction

    data object TogglePlayPause : UserAction

    data class Seek(
        val seconds: Double,
    ) : UserAction

    data object Next : UserAction

    data object Previous : UserAction

    data object Retry : UserAction

    data object Stop : UserAction

    data class AddToQueue(
        val track: Track,
        val position: QueuePosition,
        val fromSearch: Boolean,
    ) : UserAction

    data class MoveUpcoming(
        val from: Int,
        val to: Int,
    ) : UserAction

    data class RemoveUpcoming(
        val at: Int,
    ) : UserAction

    data object ToggleShuffle : UserAction

    data object CycleRepeat : UserAction

    data class SetStopAfterTrack(
        val enabled: Boolean,
    ) : UserAction

    data class SetCrossfade(
        val seconds: Int,
    ) : UserAction

    data class RestoreSession(
        val session: SavedSession,
        val prefs: PlayerPrefs,
    ) : UserAction
}

sealed interface EngineEvent : PlayerEvent {
    val loadId: Long

    data class Playing(
        override val loadId: Long,
    ) : EngineEvent

    data class Waiting(
        override val loadId: Long,
    ) : EngineEvent

    data class Paused(
        override val loadId: Long,
    ) : EngineEvent

    data class Ended(
        override val loadId: Long,
    ) : EngineEvent

    data class Failed(
        override val loadId: Long,
        val code: PlayerErrorCode,
    ) : EngineEvent

    data class Time(
        override val loadId: Long,
        val positionSeconds: Double,
        val durationSeconds: Double?,
        val seekable: Boolean,
    ) : EngineEvent
}

sealed interface ResolverEvent : PlayerEvent {
    val requestId: Long

    data class Resolved(
        override val requestId: Long,
        val audio: ResolvedAudio,
    ) : ResolverEvent

    data class Failed(
        override val requestId: Long,
        val code: PlayerErrorCode,
    ) : ResolverEvent

    data class Rejected(
        override val requestId: Long,
        val source: AudioSourceId?,
        val code: PlayerErrorCode,
    ) : ResolverEvent
}

sealed interface SystemEvent : PlayerEvent {
    data class AudioFocusLost(
        val transient: Boolean,
    ) : SystemEvent

    data object AudioFocusGained : SystemEvent

    data object BecameNoisy : SystemEvent

    data class NetworkChanged(
        val online: Boolean,
    ) : SystemEvent

    data object AppBackgrounded : SystemEvent

    data object AppForegrounded : SystemEvent
}

enum class TimerKind { ResolveRetry, LoadTimeout, BufferingGrace, StreamRetry, NetworkWait }

data class TimerFired(
    val kind: TimerKind,
    val token: Long,
) : PlayerEvent

sealed interface PlaybackEffect {
    data class Resolve(
        val requestId: Long,
        val track: Track,
        val avoid: Set<AudioSourceId>,
    ) : PlaybackEffect

    data class Load(
        val loadId: Long,
        val audio: ResolvedAudio,
        val startAtSeconds: Double,
        val autoplay: Boolean,
    ) : PlaybackEffect

    data object EnginePlay : PlaybackEffect

    data object EnginePause : PlaybackEffect

    data object EngineStop : PlaybackEffect

    data class EngineSeek(
        val seconds: Double,
    ) : PlaybackEffect

    data class StartTimer(
        val kind: TimerKind,
        val token: Long,
        val delayMs: Long,
    ) : PlaybackEffect

    data class CancelTimer(
        val kind: TimerKind,
    ) : PlaybackEffect

    data class Preload(
        val track: Track,
    ) : PlaybackEffect

    data class RecordRecentPlay(
        val track: Track,
    ) : PlaybackEffect

    data object PersistSession : PlaybackEffect

    data object ClearSession : PlaybackEffect
}
