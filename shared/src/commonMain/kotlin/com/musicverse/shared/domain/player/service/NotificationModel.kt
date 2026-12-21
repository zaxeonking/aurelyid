package com.musicverse.shared.domain.player.service

/** Tombol notifikasi media (urutan = urutan di [NotificationLayout.buttons]). */
enum class NotificationButton { Previous, Pause, Play, Next, Repeat, Like, Shuffle, Close }

/**
 * Susunan tombol notifikasi. [compact] = indeks tombol yang tampil saat notifikasi diciutkan (maks. 3).
 */
data class NotificationLayout(
    val buttons: List<NotificationButton>,
    val compact: List<Int>,
)

/** Batas tombol yang ditampilkan Android pada notifikasi media. */
const val MAX_NOTIFICATION_BUTTONS = 5

/**
 * Padanan `buildNotification` legacy **[K]**: Sebelumnya hanya bila ada; Jeda saat memutar, Putar selain itu;
 * Berikutnya hanya bila ada; lalu tombol tambahan pilihan pengguna ([extras], maks. 2 dari: Ulang, Suka, Acak); Tutup hanya
 * saat TIDAK memutar (notifikasi tidak bisa digeser selama memutar, jadi tombol Tutup disediakan ketika dijeda).
 * Ringkas = [Sebelumnya, Putar/Jeda, Berikutnya] yang ada (tombol tambahan hanya tampil saat notifikasi dibuka).
 *
 * Batas Android 5 tombol: bila dijeda dan semua tombol penuh (mis. Sebelumnya + Berikutnya + 2 tambahan), Tutup
 * tetap dipertahankan dan tombol tambahan terakhir disembunyikan selama dijeda.
 */
fun notificationLayoutOf(
    now: NowPlaying,
    extras: List<NotificationExtra> = emptyList(),
): NotificationLayout {
    val buttons = mutableListOf<NotificationButton>()
    var previous = -1
    var next = -1
    if (now.hasPrevious) {
        previous = buttons.size
        buttons += NotificationButton.Previous
    }
    val play = buttons.size
    buttons += if (now.playing) NotificationButton.Pause else NotificationButton.Play
    if (now.hasNext) {
        next = buttons.size
        buttons += NotificationButton.Next
    }
    val closeSlots = if (now.playing) 0 else 1
    val room = (MAX_NOTIFICATION_BUTTONS - buttons.size - closeSlots).coerceAtLeast(0)
    normalizeExtras(extras).take(room).forEach {
        buttons +=
            when (it) {
                NotificationExtra.Repeat -> NotificationButton.Repeat
                NotificationExtra.Like -> NotificationButton.Like
                NotificationExtra.Shuffle -> NotificationButton.Shuffle
            }
    }
    if (!now.playing) buttons += NotificationButton.Close
    return NotificationLayout(buttons, listOf(previous, play, next).filter { it >= 0 })
}

/** Aksi transport yang ditawarkan ke `MediaSession` (dipetakan ke `PlaybackState.ACTION_*` di lapisan Android). */
enum class SessionAction { Play, Pause, PlayPause, Stop, SeekTo, SkipToNext, SkipToPrevious }

/**
 * Padanan `pushPlaybackState` legacy **[K]**: Play/Pause/PlayPause/Stop selalu; SeekTo bila durasi diketahui;
 * Next/Previous bila ada. `PLAY_FROM_MEDIA_ID`/`PLAY_FROM_SEARCH` legacy SENGAJA tidak ditawarkan: tidak ada
 * penangannya sampai Android Auto (Fase 25) **[I]**. Tanpa lagu = kosong.
 */
fun sessionActionsOf(now: NowPlaying): Set<SessionAction> {
    if (!now.hasMedia) return emptySet()
    val actions =
        mutableSetOf(
            SessionAction.Play,
            SessionAction.Pause,
            SessionAction.PlayPause,
            SessionAction.Stop,
        )
    if (now.durationMs > 0L) actions += SessionAction.SeekTo
    if (now.hasNext) actions += SessionAction.SkipToNext
    if (now.hasPrevious) actions += SessionAction.SkipToPrevious
    return actions
}

/** Jenis keadaan `MediaSession`. */
enum class SessionPlaybackKind { None, Paused, Buffering, Playing }

fun sessionKindOf(now: NowPlaying): SessionPlaybackKind =
    when {
        !now.hasMedia -> SessionPlaybackKind.None
        !now.playing -> SessionPlaybackKind.Paused
        now.loading -> SessionPlaybackKind.Buffering
        else -> SessionPlaybackKind.Playing
    }

/** Kecepatan untuk `PlaybackState`: 1x hanya saat benar-benar berbunyi, selain itu 0 (bilah diam). */
fun sessionSpeedOf(now: NowPlaying): Float = if (sessionKindOf(now) == SessionPlaybackKind.Playing) 1f else 0f

/** Jendela setelah gangguan terlihat di mana notifikasi yang disingkirkan dianggap ulah ROM (legacy 3 menit). */
const val SWIPE_GRACE_MS = 3L * 60L * 1000L

/**
 * Notifikasi disingkirkan (geser / dihapus ROM). Padanan `ACTION_SWIPED` legacy **[K]**: bila sedang atau baru
 * saja terganggu (panggilan / app lain) atau masih menunggu lanjut otomatis, pasang ulang notifikasi alih-alih
 * mematikan pemutar, supaya lagu bisa lanjut sendiri. Selain itu = tutup.
 *
 * @param msSinceInterrupted selisih waktu monoton sejak terakhir terlihat terganggu; null = belum pernah.
 */
fun shouldKeepAfterSwipe(
    hasMedia: Boolean,
    interrupted: Boolean,
    waitingForInterruption: Boolean,
    msSinceInterrupted: Long?,
): Boolean {
    if (!hasMedia) return false
    val recent = msSinceInterrupted != null && msSinceInterrupted >= 0L && msSinceInterrupted < SWIPE_GRACE_MS
    return interrupted || waitingForInterruption || recent
}
