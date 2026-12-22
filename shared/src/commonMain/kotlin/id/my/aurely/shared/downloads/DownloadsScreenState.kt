package id.my.aurely.shared.downloads

import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.DownloadJob
import id.my.aurely.shared.domain.download.HeldReason
import id.my.aurely.shared.domain.download.QueueState
import id.my.aurely.shared.domain.download.Transfer
import id.my.aurely.shared.domain.playlist.UserPlaylist

data class TransferRow(
    val job: DownloadJob,
    val transfer: Transfer,
    val label: TransferLabel,
    val leading: TransferLeading,
    val affordances: TransferAffordances,
) {
    val key: String get() = job.key

    val name: String? get() = transfer.title ?: job.track.title.takeIf { it.isNotEmpty() }
}

data class DownloadsScreenState(
    val groups: DownloadGroups,
    val sections: DownloadSections,
    val summary: DownloadsSummary,
    val rows: List<TransferRow>,
    val toolbar: TransferToolbar,
    val note: ToolbarNote,
    val heldBy: HeldReason?,
    val paused: Boolean,
    val wifiOnly: Boolean,
    val chargingOnly: Boolean,
) {
    val hasQueue: Boolean get() = rows.isNotEmpty()
    val isEmpty: Boolean get() = summary.count == 0 && rows.isEmpty()
}

fun downloadsScreenOf(
    items: List<Download>,
    playlists: List<UserPlaylist>,
    queue: QueueState,
    podcastIds: Set<String> = emptySet(),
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
