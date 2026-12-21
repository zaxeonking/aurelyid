package com.musicverse.shared.domain.player.sleep

import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Pilihan menit bawaan (`SleepTimerSheet.tsx` `OPTIONS_MINUTES`). */
val SLEEP_OPTIONS_MINUTES: List<Int> = listOf(15, 30, 45, 60)

/** Batas menit untuk timer buatan sendiri: 1..720 (12 jam), seperti legacy. */
const val SLEEP_CUSTOM_MIN: Int = 1
const val SLEEP_CUSTOM_MAX: Int = 720

/** Volume mulai mengecil sebanyak ini sebelum waktunya habis (`SLEEP_FADE_MS` legacy). */
const val SLEEP_FADE_MS: Long = 30_000L

/** Kejadian sleep timer untuk pelacak jam tidur ([SleepLog]). */
sealed interface SleepTimerEvent {
    /**
     * [minutes] null = mode "akhir lagu"; di mode itu [trackEndsInMs] = perkiraan sisa lagu saat timer dimulai
     * (null bila durasi belum diketahui), dipakai sebagai perkiraan waktu tidur bila kejadian habisnya tak sempat tercatat.
     */
    data class Started(
        val minutes: Int?,
        val trackEndsInMs: Long? = null,
    ) : SleepTimerEvent

    data class Extended(
        val minutes: Int,
    ) : SleepTimerEvent

    /** Waktu habis, musik dijeda. */
    data object Fired : SleepTimerEvent

    data object Cancelled : SleepTimerEvent
}

/** Menit yang ditambahkan satu goyangan saat sleep timer berjalan. */
const val SLEEP_SHAKE_EXTEND_MIN: Int = 15

sealed interface SleepMinutesInput {
    data class Valid(
        val minutes: Int,
    ) : SleepMinutesInput

    /** Teks kosong, bukan bilangan bulat, atau di luar [SLEEP_CUSTOM_MIN]..[SLEEP_CUSTOM_MAX]. */
    data object Invalid : SleepMinutesInput
}

/** Isian "Menit sendiri": hanya bilangan bulat 1..720 (legacy `submitCustom`). Desimal ("1.5") ditolak. */
fun parseSleepMinutes(text: String): SleepMinutesInput {
    val minutes = text.trim().toIntOrNull() ?: return SleepMinutesInput.Invalid
    return if (minutes in SLEEP_CUSTOM_MIN..SLEEP_CUSTOM_MAX) SleepMinutesInput.Valid(minutes) else SleepMinutesInput.Invalid
}

/** Sisa detik, dibulatkan ke atas, tidak negatif; null bila tidak ada timer menit (`useRemainingSeconds`). */
fun sleepRemainingSeconds(
    endsAtMs: Long?,
    nowMs: Long,
): Int? {
    if (endsAtMs == null) return null
    return ceil((endsAtMs - nowMs) / 1000.0).toInt().coerceAtLeast(0)
}

/** Isi tombol/pil sleep timer: sisa waktu, "Akhir lagu", atau "Timer" (kosong). */
sealed interface SleepLabel {
    data class Remaining(
        val seconds: Int,
    ) : SleepLabel

    data object TrackEnd : SleepLabel

    data object Idle : SleepLabel
}

fun sleepLabel(
    endsAtMs: Long?,
    atTrackEnd: Boolean,
    nowMs: Long,
): SleepLabel {
    val remaining = sleepRemainingSeconds(endsAtMs, nowMs)
    return when {
        remaining != null -> SleepLabel.Remaining(remaining)
        atTrackEnd -> SleepLabel.TrackEnd
        else -> SleepLabel.Idle
    }
}

/**
 * Sleep timer (`SleepTimerContext.tsx`). Hidup di atas layar mana pun, jadi tetap jalan saat pemutar penuh ditutup.
 * Volume mulai memudar [SLEEP_FADE_MS] sebelum habis (timer yang lebih pendek memudar selama sisanya); saat habis
 * musik DIJEDA lalu volume dikembalikan penuh (bisa dilanjutkan). Mode "akhir lagu" = `stopAfterTrack` di mesin
 * pemutar; pengendali ini hanya menyalakan/mematikannya, dan UI membaca statusnya dari `PlayerQueueState`.
 *
 * Penjadwalan memakai coroutine di [scope] (proses hidup selama layanan pemutaran berjalan). Legacy juga menyerahkan
 * waktu habis ke native (`engineSetSleep`) karena JS bisa beku; di Android coroutine layanan tidak membeku, tetapi
 * belum diuji dengan layar mati lama **[?]**.
 */
class SleepTimerController(
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val pause: () -> Unit,
    private val startFade: (durationMs: Long) -> Unit,
    private val cancelFade: () -> Unit,
    private val setStopAfterTrack: (Boolean) -> Unit,
    /** Kabar untuk pelacak jam tidur (fitur baru); bawaan tidak melakukan apa-apa. */
    private val onEvent: (SleepTimerEvent) -> Unit = {},
    /** Sisa lagu yang sedang diputar (ms), untuk perkiraan waktu habis mode "akhir lagu"; null = tidak diketahui. */
    private val trackRemainingMs: () -> Long? = { null },
) {
    private val mutableEndsAt = MutableStateFlow<Long?>(null)

    /** Waktu (ms epoch) timer menit berakhir; null = tidak ada timer menit. */
    val endsAtMs: StateFlow<Long?> get() = mutableEndsAt

    private var job: Job? = null

    /** Mode "akhir lagu" sedang menunggu lagu selesai (untuk mencatat habisnya timer ke [SleepLog]). */
    private var atTrackEnd = false

    fun startMinutes(minutes: Int) {
        atTrackEnd = false
        setStopAfterTrack(false)
        arm(clock.nowMs() + minutes * 60_000L)
        onEvent(SleepTimerEvent.Started(minutes))
    }

    fun startAtTrackEnd() {
        disarm()
        atTrackEnd = true
        setStopAfterTrack(true)
        onEvent(SleepTimerEvent.Started(null, trackRemainingMs()?.coerceAtLeast(0L)))
    }

    fun cancel() {
        atTrackEnd = false
        disarm()
        setStopAfterTrack(false)
        onEvent(SleepTimerEvent.Cancelled)
    }

    /**
     * Mesin pemutar berhenti karena lagu terakhir selesai (mode "akhir lagu"): catat sebagai [SleepTimerEvent.Fired]
     * supaya jam tidurnya = saat lagu habis, bukan saat timer dimulai. Tanpa mode itu tidak berbuat apa-apa.
     */
    fun trackEndReached() {
        if (!atTrackEnd) return
        atTrackEnd = false
        onEvent(SleepTimerEvent.Fired)
    }

    /** Mode "akhir lagu" padam karena hal lain (antrean diganti, dll.), bukan karena lagu habis: dianggap dibatalkan. */
    fun trackEndAbandoned() {
        if (!atTrackEnd) return
        atTrackEnd = false
        onEvent(SleepTimerEvent.Cancelled)
    }

    /**
     * Tambah waktu timer menit yang sedang jalan (fitur baru: goyang HP = +[SLEEP_SHAKE_EXTEND_MIN] menit).
     * Pemudaran yang sudah mulai dibatalkan dan dijadwalkan ulang. Tanpa timer menit (tidak ada / mode akhir lagu)
     * tidak berbuat apa-apa dan mengembalikan false. Total dibatasi [SLEEP_CUSTOM_MAX] menit dari sekarang.
     */
    fun extend(minutes: Int): Boolean {
        val endsAt = mutableEndsAt.value ?: return false
        val now = clock.nowMs()
        val newEnd = minOf(maxOf(endsAt, now) + minutes * 60_000L, now + SLEEP_CUSTOM_MAX * 60_000L)
        arm(newEnd)
        onEvent(SleepTimerEvent.Extended(minutes))
        return true
    }

    private fun disarm() {
        job?.cancel()
        job = null
        mutableEndsAt.value = null
        cancelFade()
    }

    private fun arm(endsAt: Long) {
        job?.cancel()
        cancelFade()
        mutableEndsAt.value = endsAt
        job =
            scope.launch {
                val untilFade = endsAt - clock.nowMs() - SLEEP_FADE_MS
                if (untilFade > 0) delay(untilFade)
                val left = endsAt - clock.nowMs()
                if (left > 0) {
                    startFade(left)
                    delay(left)
                }
                fire()
            }
    }

    private fun fire() {
        pause()
        cancelFade()
        job = null
        mutableEndsAt.value = null
        onEvent(SleepTimerEvent.Fired)
    }
}
