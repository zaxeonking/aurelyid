package com.musicverse.shared.library

import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.track.Track

/** Arah geser pada baris lagu. */
enum class SwipeDirection { Right, Left }

/**
 * Aksi geser pada baris lagu (legacy `useTrackSwipe`, dibaca penuh). Di luar mode pilih: kanan = tambah ke antrean,
 * kiri = suka / batal suka (Lagu Disukai). Di mode pilih: kedua arah = pilih / batal pilih.
 */
enum class SwipeAction { AddToQueue, ToggleLike, ToggleSelect, None }

/** [isCurrent] = baris ini lagu yang sedang diputar: geser kanan tidak menambah ke antrean ([SwipeAction.None]). */
fun swipeActionFor(
    selecting: Boolean,
    direction: SwipeDirection,
    isCurrent: Boolean = false,
): SwipeAction =
    when {
        selecting -> SwipeAction.ToggleSelect
        direction == SwipeDirection.Right -> if (isCurrent) SwipeAction.None else SwipeAction.AddToQueue
        else -> SwipeAction.ToggleLike
    }

/** Lebar zona tepi layar (dp) yang diabaikan geser baris; legacy 24 px, supaya gestur Kembali sistem tidak jadi geser. */
const val SWIPE_EDGE_DP = 24f

/** True bila sentuhan di [x] (koordinat jendela) jatuh dalam [edge] dari tepi kiri/kanan layar selebar [width]. */
fun isInSwipeEdgeZone(
    x: Float,
    width: Float,
    edge: Float,
): Boolean = x < edge || x > width - edge

/** Petunjuk di celah selama menggeser (ikon + label pendek). Label ada di `strings.xml` (`swipe_hint_*`). */
enum class SwipeHint { Select, Unselect, Offline, Queue, Like, Unlike, Builtin, Playing }

/**
 * Petunjuk untuk arah [direction]. [selected] = lagu itu sudah terpilih (mode pilih), [liked] = sudah di Lagu Disukai,
 * [offlineBlocked] = offline dan belum diunduh (geser kanan tidak menambah ke antrean).
 */
fun swipeHintFor(
    selecting: Boolean,
    direction: SwipeDirection,
    selected: Boolean,
    liked: Boolean,
    offlineBlocked: Boolean,
    isCurrent: Boolean = false,
): SwipeHint =
    when (swipeActionFor(selecting, direction, isCurrent)) {
        SwipeAction.ToggleSelect -> if (selected) SwipeHint.Unselect else SwipeHint.Select
        SwipeAction.AddToQueue -> if (offlineBlocked) SwipeHint.Offline else SwipeHint.Queue
        SwipeAction.None -> SwipeHint.Playing
        SwipeAction.ToggleLike -> if (liked) SwipeHint.Unlike else SwipeHint.Like
    }

/** Teks toast hasil menambah ke antrean (legacy `QUEUE_RESULT_TEXT`); teks ada di `strings.xml` (`queue_result_*`). */
fun queueResultKey(result: QueueAddResult): String =
    when (result) {
        QueueAddResult.Started -> "started"
        QueueAddResult.Added -> "added"
        QueueAddResult.Moved -> "moved"
        QueueAddResult.Duplicate -> "duplicate"
        QueueAddResult.Current -> "current"
        QueueAddResult.Blocked -> "blocked"
        QueueAddResult.WrongKind -> "wrong_kind"
    }

/** Toast bergaya "berhasil" hanya untuk Added/Moved (legacy memberi ikon `added`). */
fun queueResultPositive(result: QueueAddResult): Boolean = result == QueueAddResult.Added || result == QueueAddResult.Moved

/**
 * Legacy `useOfflineBlock`: offline DAN belum diunduh = tidak bisa diputar, jadi tidak ditambahkan ke antrean, baris
 * redup, dan ketukan hanya memberi tahu (`OFFLINE_BLOCK_TEXT`). Online tidak pernah memblokir.
 */
fun isOfflineBlocked(
    online: Boolean,
    downloadedKeys: Set<String>,
    track: Track,
): Boolean = !online && downloadKeyOf(track) !in downloadedKeys
