package com.musicverse.shared.domain.player.lifecycle

import com.musicverse.shared.domain.player.SystemEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Penundaan sebelum "ke latar belakang" dilaporkan; menyaring pergantian Activity (rotasi, pindah layar). */
const val BACKGROUND_DEBOUNCE_MS: Long = 700L

/**
 * Menurunkan [SystemEvent.AppBackgrounded]/[SystemEvent.AppForegrounded] dari hitungan Activity yang `started`
 * (Fase 12, irisan 12.6). Tanpa `ProcessLifecycleOwner` (tidak ada dependensi baru): pemanggil meneruskan
 * `onActivityStarted`/`onActivityStopped`. Latar belakang baru dilaporkan setelah [debounceMs] tanpa Activity
 * `started` (rotasi layar menghentikan lalu memulai Activity dalam jeda singkat, dan itu bukan latar belakang).
 *
 * Mesin Fase 11 hanya menyimpan sesi saat `AppBackgrounded` (`PersistSession`) dan mencatat `foreground`.
 * Awal = di depan, sama dengan `MachineState.foreground`. Satu thread (thread utama).
 */
class AppForegroundTracker(
    private val scope: CoroutineScope,
    private val dispatch: (SystemEvent) -> Unit,
    private val debounceMs: Long = BACKGROUND_DEBOUNCE_MS,
) {
    private var started = 0
    private var foreground = true
    private var pending: Job? = null

    val isForeground: Boolean get() = foreground

    fun activityStarted() {
        started++
        pending?.cancel()
        pending = null
        if (!foreground) {
            foreground = true
            dispatch(SystemEvent.AppForegrounded)
        }
    }

    fun activityStopped() {
        if (started > 0) started--
        if (started > 0 || !foreground || pending != null) return
        pending =
            scope.launch {
                delay(debounceMs)
                pending = null
                if (started == 0 && foreground) {
                    foreground = false
                    dispatch(SystemEvent.AppBackgrounded)
                }
            }
    }
}
