package com.musicverse.shared.playerui

import com.musicverse.shared.domain.player.PlaybackStatus
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Panel antrean (PAR-QUE-03/04). Port `QueuePanel.tsx`, `UpcomingList.tsx`, `describeMainButton`. Daftar, penambahan,
 * pemindahan dan penghapusan sudah ada di `domain/player` (Fase 11); di sini hanya logika tampilan yang bisa dites.
 */

/** Tahan lama sebelum menu muncul (ms) dan jarak geser (dp) yang masih dianggap diam. */
const val QUEUE_LONG_PRESS_MS: Long = 450L
const val QUEUE_LONG_PRESS_SLOP: Float = 10f

/** Jarak (dp) dari tepi area gulir yang memicu gulir otomatis saat menyeret, dan kecepatan puncaknya (dp/frame). */
const val QUEUE_EDGE_ZONE: Float = 56f
const val QUEUE_EDGE_MAX_STEP: Int = 12

/** Baris yang dipegang sedikit membesar; baris yang bergeser memberi tempat selama 300 ms. */
const val QUEUE_PICKUP_SCALE: Float = 1.03f
const val QUEUE_SHIFT_MS: Int = 300
const val QUEUE_SETTLE_MS: Int = 360

/** Tinggi baris bila belum terukur. */
const val QUEUE_DEFAULT_ROW_HEIGHT: Float = 60f

/** Tombol utama baris "Sedang diputar"/kontrol: mengikuti status audio SEBENARNYA (`describeMainButton`). */
enum class MainButtonKind { Play, Pause, Busy, Retry }

enum class MainButtonLabel {
    Pause,
    Resume,
    Searching,
    LoadingPausable,
    BufferingPausable,
    Replay,
    Retry,
    Play,
}

data class MainButton(
    val kind: MainButtonKind,
    val label: MainButtonLabel,
    val disabled: Boolean,
)

fun describeMainButton(status: PlaybackStatus): MainButton =
    when (status) {
        PlaybackStatus.Playing -> MainButton(MainButtonKind.Pause, MainButtonLabel.Pause, false)
        PlaybackStatus.Paused -> MainButton(MainButtonKind.Play, MainButtonLabel.Resume, false)
        PlaybackStatus.Resolving -> MainButton(MainButtonKind.Busy, MainButtonLabel.Searching, true)
        PlaybackStatus.Loading -> MainButton(MainButtonKind.Busy, MainButtonLabel.LoadingPausable, false)
        PlaybackStatus.Buffering -> MainButton(MainButtonKind.Busy, MainButtonLabel.BufferingPausable, false)
        PlaybackStatus.Ended -> MainButton(MainButtonKind.Retry, MainButtonLabel.Replay, false)
        PlaybackStatus.Error -> MainButton(MainButtonKind.Retry, MainButtonLabel.Retry, false)
        PlaybackStatus.Idle -> MainButton(MainButtonKind.Play, MainButtonLabel.Play, true)
    }

/** Teks status di baris aktif (`STATUS_TEXT`); kunci string, null = pakai nama artis. */
enum class StatusText { Searching, Loading, Buffering, Playing, Paused, Ended, Error }

fun statusTextOf(status: PlaybackStatus): StatusText? =
    when (status) {
        PlaybackStatus.Idle -> null
        PlaybackStatus.Resolving -> StatusText.Searching
        PlaybackStatus.Loading -> StatusText.Loading
        PlaybackStatus.Buffering -> StatusText.Buffering
        PlaybackStatus.Playing -> StatusText.Playing
        PlaybackStatus.Paused -> StatusText.Paused
        PlaybackStatus.Ended -> StatusText.Ended
        PlaybackStatus.Error -> StatusText.Error
    }

/**
 * Baris kedua pada baris aktif: galat = teks galat; memutar = artis; selain itu teks status, jatuh ke artis bila
 * kosong (`isError ? STATUS_TEXT.error : playing ? artists : STATUS_TEXT[status] || artists`).
 */
sealed interface NowSubtitle {
    data class Artist(val text: String) : NowSubtitle

    data class Status(val text: StatusText) : NowSubtitle
}

fun nowSubtitle(
    status: PlaybackStatus,
    artists: String,
): NowSubtitle {
    if (status == PlaybackStatus.Error) return NowSubtitle.Status(StatusText.Error)
    if (status == PlaybackStatus.Playing) return NowSubtitle.Artist(artists)
    val t = statusTextOf(status) ?: return NowSubtitle.Artist(artists)
    return NowSubtitle.Status(t)
}

/** "n / total" di kepala panel (n 1-based). Null bila posisi tak sah. */
fun queuePositionText(
    currentIndex: Int?,
    size: Int,
): String? = if (currentIndex == null || currentIndex !in 0 until size) null else "${currentIndex + 1} / $size"

/** Kepala bagian "Berikutnya": hitungan hanya bila ada isi; akhiran acak bila acak menyala. */
data class UpcomingHeading(
    val count: Int,
    val shuffle: Boolean,
) {
    val showCount: Boolean get() = count > 0
}

fun upcomingHeading(
    count: Int,
    shuffle: Boolean,
): UpcomingHeading = UpcomingHeading(count, shuffle)

/** Posisi tujuan saat baris di [from] digeser [dy] (dp, sudah termasuk gulir) dengan tinggi baris [rowHeight]. */
fun reorderTarget(
    from: Int,
    dy: Float,
    rowHeight: Float,
    count: Int,
): Int {
    if (count <= 0) return 0
    val h = if (rowHeight > 0f) rowHeight else QUEUE_DEFAULT_ROW_HEIGHT
    return min(count - 1, max(0, from + (dy / h).roundToInt()))
}

/** Geser baris lain yang memberi tempat: naik satu tinggi bila baris pindah ke bawahnya, turun bila ke atasnya. */
fun rowShift(
    position: Int,
    from: Int,
    to: Int,
    rowHeight: Float,
): Float =
    when {
        position == from -> 0f
        from < to && position > from && position <= to -> -rowHeight
        from > to && position < from && position >= to -> rowHeight
        else -> 0f
    }

/** Gulir otomatis (dp per frame, negatif = ke atas) menurut jarak jari ke tepi atas/bawah area gulir. */
fun autoScrollStep(
    pointerToTop: Float,
    pointerToBottom: Float,
): Int {
    if (pointerToTop < QUEUE_EDGE_ZONE) {
        return -ceil((QUEUE_EDGE_ZONE - max(pointerToTop, 0f)) / QUEUE_EDGE_ZONE * QUEUE_EDGE_MAX_STEP).toInt()
    }
    if (pointerToBottom < QUEUE_EDGE_ZONE) {
        return ceil((QUEUE_EDGE_ZONE - max(pointerToBottom, 0f)) / QUEUE_EDGE_ZONE * QUEUE_EDGE_MAX_STEP).toInt()
    }
    return 0
}

/** Hasil lepas: [move] null bila tak berpindah. [settleOffset] = selisih awal animasi meluncur ke slot baru. */
data class ReorderRelease(
    val move: Pair<Int, Int>?,
    val settleOffset: Float,
    val settleIndex: Int,
)

fun reorderRelease(
    from: Int,
    dy: Float,
    rowHeight: Float,
    count: Int,
    commit: Boolean,
): ReorderRelease {
    val h = if (rowHeight > 0f) rowHeight else QUEUE_DEFAULT_ROW_HEIGHT
    val to = reorderTarget(from, dy, h, count)
    val moved = commit && to != from
    return ReorderRelease(
        move = if (moved) from to to else null,
        settleOffset = dy - (if (moved) to - from else 0) * h,
        settleIndex = if (moved) to else from,
    )
}

/** Panah atas/bawah pada pegangan: tujuan bergeser satu; null bila keluar rentang (tak ada tindakan). */
fun nudgeTarget(
    position: Int,
    delta: Int,
    count: Int,
): Int? {
    if (abs(delta) != 1) return null
    val to = position + delta
    return if (to in 0 until count) to else null
}

/** Pegangan seret dinonaktifkan bila tak ada yang bisa ditukar. */
fun canReorder(count: Int): Boolean = count >= 2

/**
 * Menu baris "Berikutnya" memakai id lagu (bukan posisi) supaya tetap benar bila antrean berubah saat terbuka. Hasil:
 * posisi saat ini, atau null bila lagunya sudah tidak ada di "Berikutnya" (mis. jadi lagu aktif) = menu harus tutup.
 */
fun menuPositionOf(
    upcomingIds: List<String>,
    menuTrackId: String?,
): Int? = if (menuTrackId == null) null else upcomingIds.indexOf(menuTrackId).takeIf { it >= 0 }

/** Menu perlu ditutup sendiri. */
fun shouldAutoCloseMenu(
    upcomingIds: List<String>,
    menuTrackId: String?,
): Boolean = menuTrackId != null && menuPositionOf(upcomingIds, menuTrackId) == null
