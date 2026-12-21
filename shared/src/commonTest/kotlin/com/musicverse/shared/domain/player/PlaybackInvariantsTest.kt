package com.musicverse.shared.domain.player

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.AudioSourceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Penjelajahan EKSHAUSTIF (BFS) ruang keadaan dari `Idle`: pada setiap keadaan yang terjangkau, SEMUA jenis event
 * dikirim (versi sah dan versi basi) dan invarian diperiksa. Ini yang membuktikan "semua transisi penting dites tanpa
 * UI": bukan hanya jalur yang terpikirkan penulis tes.
 */
class PlaybackInvariantsTest {
    private val sample = tracks(3)

    private fun eventsFor(s: MachineState): List<PlayerEvent> {
        val id = s.epoch
        return buildList {
            add(UserAction.PlayQueue(sample, 0))
            add(UserAction.PlayQueue(sample, 2))
            add(UserAction.PlayQueueItem(1))
            add(UserAction.PlayQueueItem(9))
            add(UserAction.Pause)
            add(UserAction.Resume)
            add(UserAction.TogglePlayPause)
            add(UserAction.Seek(50.0))
            add(UserAction.Seek(500.0))
            add(UserAction.Next)
            add(UserAction.Previous)
            add(UserAction.Retry)
            add(UserAction.Stop)
            add(UserAction.AddToQueue(track(7), QueuePosition.Next, true))
            add(UserAction.AddToQueue(track(2), QueuePosition.Next, false))
            add(UserAction.MoveUpcoming(0, 1))
            add(UserAction.RemoveUpcoming(0))
            add(UserAction.ToggleShuffle)
            add(UserAction.CycleRepeat)
            add(UserAction.SetStopAfterTrack(true))
            add(UserAction.SetCrossfade(3))
            add(UserAction.RestoreSession(SavedSession(sample, 1, null, 12.0), PlayerPrefs()))
            for (l in listOf(id, id - 1)) {
                add(EngineEvent.Playing(l))
                add(EngineEvent.Waiting(l))
                add(EngineEvent.Paused(l))
                add(EngineEvent.Ended(l))
                add(EngineEvent.Failed(l, PlayerErrorCode.Network))
                add(EngineEvent.Failed(l, PlayerErrorCode.Decode))
                add(EngineEvent.Failed(l, PlayerErrorCode.Unsupported))
                add(EngineEvent.Time(l, 190.0, 200.0, true))
                add(EngineEvent.Time(l, 5.0, null, false))
                add(ResolverEvent.Resolved(l, audio()))
                add(ResolverEvent.Failed(l, PlayerErrorCode.ResolveFailed))
                add(ResolverEvent.Failed(l, PlayerErrorCode.Network))
                add(ResolverEvent.Failed(l, PlayerErrorCode.NoAudio))
                add(ResolverEvent.Rejected(l, AudioSourceId("plugin:x"), PlayerErrorCode.ClipOnly))
                for (k in TimerKind.entries) add(TimerFired(k, l))
            }
            add(SystemEvent.AudioFocusLost(true))
            add(SystemEvent.AudioFocusLost(false))
            add(SystemEvent.AudioFocusGained)
            add(SystemEvent.BecameNoisy)
            add(SystemEvent.NetworkChanged(false))
            add(SystemEvent.NetworkChanged(true))
            add(SystemEvent.AppBackgrounded)
            add(SystemEvent.AppForegrounded)
        }
    }

    private fun check(
        before: MachineState,
        event: PlayerEvent,
        t: Transition,
    ) {
        val after = t.state
        val ctx = "${before.status} --${event}--> ${after.status}"
        val p = after.playback

        // 1. `Playing` hanya lewat laporan mesin (atau tetap Playing).
        if (after.status == PlaybackStatus.Playing && before.status != PlaybackStatus.Playing) {
            assertTrue(event is EngineEvent.Playing, "Playing tanpa konfirmasi mesin: $ctx")
        }
        // 2. Antrean/indeks/urutan acak konsisten, dan lagu aktif = queue[currentIndex].
        assertTrue(p.hasConsistentQueue(), "antrean tak konsisten: $ctx")
        val idx = p.currentIndex
        if (idx != null) assertEquals(p.queue[idx], p.currentTrack, "currentTrack != queue[index]: $ctx")
        // 3. Idle = tidak ada lagu; selain Idle = ada lagu aktif.
        if (after.status == PlaybackStatus.Idle) assertTrue(p.currentTrack == null && p.queue.isEmpty(), "Idle berisi lagu: $ctx")
        else assertTrue(p.currentTrack != null && idx != null, "non-Idle tanpa lagu: $ctx")
        // 4. Galat hanya pada status Error.
        assertEquals(after.status == PlaybackStatus.Error, p.error != null, "galat tak sinkron: $ctx")
        // 5. Status aktif tanpa niat memutar hanya boleh `Paused`/`Ended`/`Error`/`Idle`.
        if (after.status == PlaybackStatus.Paused || after.status == PlaybackStatus.Idle ||
            after.status == PlaybackStatus.Ended || after.status == PlaybackStatus.Error
        ) {
            assertTrue(!after.wantsPlaying, "wantsPlaying menyala pada ${after.status}: $ctx")
        }
        if (after.status == PlaybackStatus.Resolving || after.status.isActive) {
            assertTrue(after.wantsPlaying, "status aktif tanpa niat memutar: $ctx")
        }
        // 6. Penghitung tidak pernah melewati batas.
        assertTrue(after.trackRetries <= PlaybackPolicy.STREAM_RETRY_PER_TRACK, "trackRetries lewat batas: $ctx")
        assertTrue(after.linkRetries <= PlaybackPolicy.STREAM_RETRY_PER_LINK, "linkRetries lewat batas: $ctx")
        assertTrue(after.mismatchRetries <= PlaybackPolicy.MISMATCH_RETRY_MAX, "mismatchRetries lewat batas: $ctx")
        assertTrue(after.resolveFailures < PlaybackPolicy.RESOLVE_MAX_ATTEMPTS, "resolveFailures lewat batas: $ctx")
        // 7. Epoch tidak pernah mundur.
        assertTrue(after.epoch >= before.epoch, "epoch mundur: $ctx")
        // 8. Resolve hanya dikirim dalam status Resolving; Load hanya menghasilkan status Loading.
        if (t.effects.any { it is PlaybackEffect.Resolve }) assertEquals(PlaybackStatus.Resolving, after.status, ctx)
        if (t.effects.any { it is PlaybackEffect.Load }) assertEquals(PlaybackStatus.Loading, after.status, ctx)
        // 9. Efek `Resolve`/`Load` memakai epoch yang sedang berlaku (jawaban sah bisa dicocokkan).
        for (e in t.effects) {
            if (e is PlaybackEffect.Resolve) assertEquals(after.epoch, e.requestId, ctx)
            if (e is PlaybackEffect.Load) assertEquals(after.epoch, e.loadId, ctx)
            if (e is PlaybackEffect.StartTimer) assertEquals(after.epoch, e.token, "timer salah epoch: $ctx")
        }
        // 10. Status Error membawa kode, dan tidak ada niat memutar.
        if (after.status == PlaybackStatus.Error) assertTrue(p.error is MvError.Playback, ctx)
    }

    @Test
    fun invariantsHoldOverEveryReachableStateAndEveryEvent() {
        val machine = PlaybackMachine(ReverseShuffle())
        val seen = HashSet<MachineState>()
        var frontier = listOf(MachineState())
        seen += frontier
        var transitions = 0
        var depth = 0
        while (frontier.isNotEmpty() && depth < 6 && seen.size < 40_000) {
            val next = ArrayList<MachineState>()
            val now = 1_000_000L + depth * 700_000L // melewati jendela 2,5 dtk dan 10 menit di kedalaman tertentu
            for (s in frontier) {
                for (e in eventsFor(s)) {
                    val t = machine.reduce(s, e, now)
                    check(s, e, t)
                    transitions++
                    if (seen.add(t.state)) next += t.state
                }
            }
            frontier = next
            depth++
        }
        // Semua 8 status benar-benar terjangkau (bukan tes kosong).
        assertEquals(PlaybackStatus.entries.toSet(), seen.map { it.status }.toSet())
        assertTrue(transitions > 50_000, "terlalu sedikit transisi diperiksa: $transitions")
    }

    @Test
    fun staleEventsNeverChangeAnyReachableState() {
        val machine = PlaybackMachine(ReverseShuffle())
        val seen = HashSet<MachineState>()
        var frontier = listOf(MachineState())
        var depth = 0
        var checked = 0
        while (frontier.isNotEmpty() && depth < 4) {
            val next = ArrayList<MachineState>()
            for (s in frontier) {
                for (e in eventsFor(s)) {
                    val t = machine.reduce(s, e, 1_000_000L)
                    if (seen.add(t.state)) next += t.state
                }
                val stale = s.epoch - 1
                val staleEvents =
                    listOf(
                        EngineEvent.Playing(stale),
                        EngineEvent.Ended(stale),
                        EngineEvent.Failed(stale, PlayerErrorCode.Decode),
                        EngineEvent.Time(stale, 1.0, 2.0, true),
                        ResolverEvent.Resolved(stale, audio()),
                        ResolverEvent.Failed(stale, PlayerErrorCode.Network),
                        TimerFired(TimerKind.LoadTimeout, stale),
                        TimerFired(TimerKind.ResolveRetry, stale),
                        TimerFired(TimerKind.NetworkWait, stale),
                    )
                for (e in staleEvents) {
                    val t = machine.reduce(s, e, 1_000_000L)
                    assertEquals(s, t.state, "event basi mengubah state: ${s.status} $e")
                    assertTrue(t.effects.isEmpty(), "event basi menghasilkan efek: $e")
                    checked++
                }
            }
            frontier = next
            depth++
        }
        assertTrue(checked > 1_000, "terlalu sedikit kasus basi diperiksa: $checked")
    }
}
