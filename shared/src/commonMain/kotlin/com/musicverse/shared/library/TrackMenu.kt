package com.musicverse.shared.library

import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.player.QueuePosition
import com.musicverse.shared.domain.player.QueueSnapshot
import com.musicverse.shared.domain.player.addToQueue
import com.musicverse.shared.domain.track.Track

/**
 * Entri menu lagu untuk baris di detail "Playlist saya" (legacy `TrackMenuSheet`, `place = 'my-playlist'`, dibaca dari
 * `components/player/TrackMenuSheet.tsx`). Tahan lama pada baris dan tombol `⋯` membuka menu ini; tahan lama BUKAN mode pilih.
 * Hanya entri yang sudah punya pendukung di Android; unduh, dan "Hapus dari
 * antrean" menunggu fasenya (lihat `22-legacy-audit.md`).
 */
enum class TrackMenuItem {
    PlayNow,
    PlayNext,
    AddToQueue,
    SaveToPlaylist,
    CopyToPlaylist,
    MoveToPlaylist,
    MoveAll,
    RemoveFromPlaylist,
    ReleasePin,
    StartRadio,

    /** "Unduh untuk offline" (Fase 24); entri terakhir seperti di legacy `TrackMenuSheet`. */
    Download,
}

/** Satu entri: [enabled] false = abu-abu (legacy `disabled={isCurrent}`). */
data class TrackMenuEntry(
    val item: TrackMenuItem,
    val enabled: Boolean = true,
)

/** Keadaan antrean yang mempengaruhi menu. [queue] kosong = belum ada antrean. */
data class MenuQueueContext(
    val queue: QueueSnapshot,
    val currentTrack: Track?,
)

/** Lagu yang sedang aktif di antrean (`index` menunjuk lagu itu), atau null bila antrean kosong / belum ada yang aktif. */
fun QueueSnapshot.currentTrackOrNull(): Track? = index?.let { queue.getOrNull(it) }

/** True bila [track] adalah lagu yang sedang diputar di [snapshot]. */
fun isCurrentTrack(
    snapshot: QueueSnapshot,
    track: Track,
): Boolean = snapshot.currentTrackOrNull()?.id == track.id

private fun MenuQueueContext.isCurrent(track: Track): Boolean = currentTrack?.id == track.id

/**
 * Menu untuk [track] di playlist asal ([inSource] = lagu ini memang ada di playlist asal).
 * "Putar berikutnya" selalu tampil dan aktif. "Tambah ke antrean" TIDAK tampil untuk lagu yang sedang diputar
 * ([isCurrentTrack]) supaya lagu aktif tidak terduplikasi di antrean.
 */
fun trackMenuEntries(
    track: Track,
    ctx: MenuQueueContext,
    inSource: Boolean,
    /** Lagu punya pilihan sumber manual yang tersimpan (`ManualPinner.current` != null). */
    hasPin: Boolean = false,
    /** Baris hasil Cari: `canQueue` selalu benar (`canQueue = !hasQueue || fromSearch || belongsToQueue` legacy). */
    fromSearch: Boolean = false,
    /** Layar pemanggil bisa mengantre unduhan; false = entri unduh tidak ditampilkan. */
    canDownload: Boolean = false,
): List<TrackMenuEntry> {
    return buildList {
        add(TrackMenuEntry(TrackMenuItem.PlayNow))
        add(TrackMenuEntry(TrackMenuItem.PlayNext))
        if (!ctx.isCurrent(track)) add(TrackMenuEntry(TrackMenuItem.AddToQueue))
        add(TrackMenuEntry(TrackMenuItem.SaveToPlaylist))
        if (inSource) {
            add(TrackMenuEntry(TrackMenuItem.CopyToPlaylist))
            add(TrackMenuEntry(TrackMenuItem.MoveToPlaylist))
            add(TrackMenuEntry(TrackMenuItem.MoveAll))
            add(TrackMenuEntry(TrackMenuItem.RemoveFromPlaylist))
        }
        // Urutan legacy `TrackMenuSheet`: lepas pilihan manual, radio (mengganti antrean).
        if (hasPin) add(TrackMenuEntry(TrackMenuItem.ReleasePin))
        add(TrackMenuEntry(TrackMenuItem.StartRadio))
        if (canDownload) add(TrackMenuEntry(TrackMenuItem.Download))
    }
}

/**
 * Hasil menambah [track] ke antrean dari playlist (bukan hasil cari) untuk toast: dihitung dari [QueueSnapshot] yang sama
 * dengan yang dipakai mesin pemutar, jadi pesannya cocok dengan yang akan terjadi. Tidak mengubah apa pun.
 */
fun previewQueueAdd(
    snapshot: QueueSnapshot,
    track: Track,
    position: QueuePosition,
    fromSearch: Boolean = false,
): QueueAddResult = addToQueue(snapshot, track, position, fromSearch).result ?: QueueAddResult.Blocked
