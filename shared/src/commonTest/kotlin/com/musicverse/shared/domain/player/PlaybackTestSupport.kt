package com.musicverse.shared.domain.player

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

internal fun track(
    i: Int,
    durationSeconds: Int? = 200,
) = Track(TrackId("t$i"), "T$i", "A", "", durationSeconds, null, "https://x/$i", null)

internal fun tracks(n: Int) = List(n) { track(it) }

internal fun audio(source: String? = "plugin:ytmusic") =
    ResolvedAudio("https://stream/x", source?.let { AudioSourceId(it) }, null, null, false, null)

/** Urutan acak tetap untuk tes: kebalikan, dimulai dari indeks awal. */
internal class ReverseShuffle : ShuffleStrategy {
    override fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int> = listOf(startIndex) + (queue.size - 1 downTo 0).filter { it != startIndex }
}

/** Menjalankan mesin langkah demi langkah dan mengumpulkan efek. */
internal class Harness(
    restartQueue: Boolean = false,
    initial: MachineState = MachineState(),
) {
    val machine = PlaybackMachine(ReverseShuffle(), restartQueue)
    var s: MachineState = initial
    var now: Long = 1_000_000L
    var effects: List<PlaybackEffect> = emptyList()
    val allEffects = mutableListOf<PlaybackEffect>()

    val status get() = s.status
    val epoch get() = s.epoch

    fun send(
        e: PlayerEvent,
        at: Long = now,
    ): Harness {
        now = at
        val t = machine.reduce(s, e, at)
        s = t.state
        effects = t.effects
        allEffects += t.effects
        return this
    }

    fun advance(ms: Long): Harness {
        now += ms
        return this
    }

    inline fun <reified T : PlaybackEffect> effectsOf(): List<T> = effects.filterIsInstance<T>()

    fun play(
        queue: List<Track> = tracks(3),
        index: Int = 0,
    ) = send(UserAction.PlayQueue(queue, index))

    fun resolve(a: ResolvedAudio = audio()) = send(ResolverEvent.Resolved(epoch, a))

    fun engine(
        e: (Long) -> EngineEvent,
    ) = send(e(epoch))

    /** Sampai `Playing` lewat jalur sah. */
    fun playing(
        queue: List<Track> = tracks(3),
        index: Int = 0,
    ): Harness {
        play(queue, index)
        resolve()
        engine { EngineEvent.Playing(it) }
        check(status == PlaybackStatus.Playing)
        return this
    }

    fun time(
        position: Double,
        duration: Double? = 200.0,
        seekable: Boolean = true,
    ) = engine { EngineEvent.Time(it, position, duration, seekable) }

    fun errorCode(): PlayerErrorCode? = (s.playback.error as? MvError.Playback)?.code
}
