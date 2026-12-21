package com.musicverse.shared.downloads

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.HeldReason
import com.musicverse.shared.domain.download.QueueState
import com.musicverse.shared.domain.download.Transfer
import com.musicverse.shared.domain.playlist.UserPlaylist

/*
 * Fase 24.2 — state layar Unduhan = gabungan murni (daftar terunduh + playlist + antrean). Tanpa Compose/Android supaya
 * bisa dites; `androidApp/.../ui/downloads/DownloadsModel.kt` hanya menggabungkan tiga aliran data ke fungsi ini.
 */

/**
 * Satu baris antrean: lagu + status transfernya. [job] dibawa agar UI bisa memakai judul dari [Track]. Keputusan
 * tampilan (teks status, ikon kiri, tombol yang ada) sudah dihitung di sini supaya Compose tidak memutuskan apa pun.
 */
data class TransferRow(
    val job: DownloadJob,
    val transfer: Transfer,
    val label: TransferLabel,
    val leading: TransferLeading,
    val affordances: TransferAffordances,
) {
    val key: String get() = job.key

    /** Nama tampil: judul dari transfer bila ada, kalau tidak judul lagunya (legacy `transfer.title ?? track.title`). */
    val name: String? get() = transfer.title ?: job.track.title.takeIf { it.isNotEmpty() }
}

data class DownloadsScreenState(
    val groups: DownloadGroups,
    /** [groups] dibagi: bagian Playlist dan bagian Podcast (lihat [splitDownloadGroups]). */
    val sections: DownloadSections,
    val summary: DownloadsSummary,
    /** Urutan: lagu yang sedang jalan, lalu menunggu (urutan antrean), lalu yang gagal. [I] urutan legacy belum dicocokkan. */
    val rows: List<TransferRow>,
    val toolbar: TransferToolbar,
    /** Keterangan kecil di samping tombol toolbar. */
    val note: ToolbarNote,
    /** Syarat Wi-Fi/cas yang sedang menahan antrean; null bila tak ada. */
    val heldBy: HeldReason?,
    val paused: Boolean,
    /** Setelan yang ditampilkan di tautan "Pengaturan unduhan: …". */
    val wifiOnly: Boolean,
    val chargingOnly: Boolean,
) {
    val hasQueue: Boolean get() = rows.isNotEmpty()
    val isEmpty: Boolean get() = summary.count == 0 && rows.isEmpty()
}

/**
 * Menggabungkan tiga sumber jadi satu state. Lagu yang ada di antrean tetapi belum punya [Transfer] dilewati (belum ada
 * yang bisa ditampilkan); kunci ganda antara `current`, `queue`, dan `failed` hanya tampil sekali (yang pertama menang).
 */
fun downloadsScreenOf(
    items: List<Download>,
    playlists: List<UserPlaylist>,
    queue: QueueState,
    /** Id playlist buatan yang ditandai podcast; kosong = semuanya bagian Playlist (+ episode `ytpod:` satuan ke Podcast). */
    podcastIds: Set<String> = emptySet(),
    /** Identitas episode podcast yang diketahui (lihat `UserPlaylistRepository.episodeIdentities`). */
    episodeIdentities: Set<String> = emptySet(),
): DownloadsScreenState {
    val seen = HashSet<String>()
    val rows = ArrayList<TransferRow>()

    fun add(job: DownloadJob) {
        val transfer = queue.transfers[job.key] ?: return
        if (!seen.add(job.key)) return
        rows.add(
            TransferRow(
                job = job,
                transfer = transfer,
                label = transferLabelOf(transfer, queue.paused, queue.unmetCondition),
                leading = transferLeadingOf(transfer, queue.paused, queue.unmetCondition),
                affordances = transferAffordancesOf(transfer),
            ),
        )
    }
    queue.current?.let(::add)
    queue.queue.forEach(::add)
    queue.failed.values.forEach { add(it.job) }

    val toolbar = transferToolbarOf(queue.transfers.values)
    val groups = groupDownloads(items, playlists)
    return DownloadsScreenState(
        groups = groups,
        sections = splitDownloadGroups(groups, podcastIds, episodeIdentities),
        summary = downloadsSummaryOf(items),
        rows = rows,
        toolbar = toolbar,
        note = toolbarNoteOf(queue.paused, queue.restored, toolbar.working, queue.unmetCondition),
        heldBy = queue.unmetCondition,
        paused = queue.paused,
        wifiOnly = queue.settings.wifiOnly,
        chargingOnly = queue.settings.chargingOnly,
    )
}
