package id.my.aurely.shared.downloads

import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.HeldReason
import id.my.aurely.shared.domain.download.LocalMediaState
import id.my.aurely.shared.domain.download.LocalScanStatus
import id.my.aurely.shared.domain.download.Transfer
import id.my.aurely.shared.domain.download.TransferStatus
import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX
import id.my.aurely.shared.search.isSameSong
import id.my.aurely.shared.search.songRef

const val SINGLES_GROUP_ID: String = "__single"

const val PODCAST_SINGLES_GROUP_ID: String = "__podcast_single"

const val LOCAL_PAGE_SIZE: Int = 100

data class DownloadGroup(
    val id: String,
    val name: String,
    val rows: List<Download>,
)

data class DownloadGroups(
    val groups: List<DownloadGroup>,
    val singles: List<Download>,
)

fun groupDownloads(
    items: List<Download>,
    playlists: List<UserPlaylist>,
): DownloadGroups {
    val byKey = LinkedHashMap<String, Download>()
    for (item in items) byKey[item.key] = item
    val inPlaylist = HashSet<String>()
    val built = ArrayList<DownloadGroup>()
    for (playlist in playlists) {
        val seen = HashSet<String>()
        val rows = ArrayList<Download>()
        for (track in playlist.tracks) {
            val key = downloadKeyOf(track)
            val item = byKey[key] ?: continue
            if (!seen.add(key)) continue
            inPlaylist.add(key)
            rows.add(item)
        }
        if (rows.isNotEmpty()) built.add(DownloadGroup(playlist.id, playlist.name, rows))
    }
    return DownloadGroups(built, items.filter { it.key !in inPlaylist })
}

data class DownloadSections(
    val playlists: DownloadGroups,
    val podcasts: DownloadGroups,
)

fun Download.isPodcastEpisode(episodeIdentities: Set<String> = emptySet()): Boolean =
    track.id.value.startsWith(PODCAST_TRACK_PREFIX) || (episodeIdentities.isNotEmpty() && trackIdentity(track) in episodeIdentities)

fun splitDownloadGroups(
    groups: DownloadGroups,
    podcastIds: Set<String>,
    episodeIdentities: Set<String> = emptySet(),
): DownloadSections {
    val (podGroups, plainGroups) = groups.groups.partition { it.id in podcastIds }
    val (podSingles, plainSingles) = groups.singles.partition { it.isPodcastEpisode(episodeIdentities) }
    return DownloadSections(
        playlists = DownloadGroups(plainGroups, plainSingles),
        podcasts = DownloadGroups(podGroups, podSingles),
    )
}

data class DownloadsSummary(
    val count: Int,
    val bytes: Long,
)

fun downloadsSummaryOf(items: List<Download>): DownloadsSummary = DownloadsSummary(items.size, items.sumOf { it.bytes })

data class RemoveConfirm(
    val groupId: String,
    val name: String,
    val count: Int,
    val bytes: Long,
    val sharedWithOthers: Int,
    val keys: Set<String>,
    val podcast: Boolean = false,
) {
    val isSingles: Boolean get() = groupId == SINGLES_GROUP_ID || groupId == PODCAST_SINGLES_GROUP_ID
}

fun removeConfirmFor(
    groupId: String,
    name: String,
    rows: List<Download>,
    groups: List<DownloadGroup>,
    podcast: Boolean = false,
): RemoveConfirm {
    val keys = LinkedHashSet<String>()
    for (row in rows) keys.add(row.key)
    val shared = HashSet<String>()
    for (other in groups) {
        if (other.id == groupId) continue
        for (row in other.rows) if (row.key in keys) shared.add(row.key)
    }
    return RemoveConfirm(groupId, name, rows.size, rows.sumOf { it.bytes }, shared.size, keys, podcast)
}

sealed interface TransferLabel {
    data object Held : TransferLabel

    data object HeldPreparing : TransferLabel

    data object Paused : TransferLabel

    data class WaitingFor(
        val what: String,
    ) : TransferLabel

    data object WaitingQueue : TransferLabel

    data object PreparingThenPaused : TransferLabel

    data class Preparing(
        val message: String?,
    ) : TransferLabel

    data class Downloading(
        val percent: Int,
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    data class DownloadingBytes(
        val bytes: Long,
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    data class DownloadingPlain(
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    data class Failed(
        val message: String?,
    ) : TransferLabel
}

fun transferLabelOf(
    transfer: Transfer,
    paused: Boolean,
    heldBy: HeldReason?,
): TransferLabel {
    if (transfer.held && (transfer.status == TransferStatus.Queued || transfer.status == TransferStatus.Downloading)) return TransferLabel.Held
    if (transfer.held && transfer.status == TransferStatus.Resolving) return TransferLabel.HeldPreparing
    val pausedAfterThis = paused && !transfer.forced
    return when (transfer.status) {
        TransferStatus.Queued ->
            when {
                paused -> TransferLabel.Paused
                heldBy != null -> TransferLabel.WaitingFor(heldBy.text)
                else -> TransferLabel.WaitingQueue
            }
        TransferStatus.Resolving ->
            when {
                pausedAfterThis -> TransferLabel.PreparingThenPaused
                else -> TransferLabel.Preparing(transfer.message?.takeIf { it.isNotEmpty() })
            }
        TransferStatus.Downloading ->
            when {
                transfer.percent != null -> TransferLabel.Downloading(transfer.percent, pausedAfterThis)
                transfer.bytes != null && transfer.bytes != 0L -> TransferLabel.DownloadingBytes(transfer.bytes, pausedAfterThis)
                else -> TransferLabel.DownloadingPlain(pausedAfterThis)
            }
        TransferStatus.Error -> TransferLabel.Failed(transfer.message)
    }
}

enum class TransferLeading { Error, Resume, Paused, NoWifi, NoCharge, Working, Spinner }

fun transferLeadingOf(
    transfer: Transfer,
    paused: Boolean,
    heldBy: HeldReason?,
): TransferLeading =
    when {
        transfer.status == TransferStatus.Error -> TransferLeading.Error
        transfer.status == TransferStatus.Queued ||
            transfer.status == TransferStatus.Resolving ||
            transfer.status == TransferStatus.Downloading ->
            when {
                transfer.held -> TransferLeading.Resume
                transfer.status == TransferStatus.Queued && paused -> TransferLeading.Paused
                transfer.status == TransferStatus.Queued && heldBy != null ->
                    if (heldBy == HeldReason.Charging) TransferLeading.NoCharge else TransferLeading.NoWifi
                else -> TransferLeading.Working
            }
        else -> TransferLeading.Spinner
    }

data class TransferAffordances(
    val showProgress: Boolean,
    val determinate: Boolean,
    val canToggleHold: Boolean,
    val showManualSearch: Boolean,
    val showRetry: Boolean,
    val showClose: Boolean,
)

fun transferAffordancesOf(transfer: Transfer): TransferAffordances {
    val active = transfer.status == TransferStatus.Downloading || transfer.status == TransferStatus.Resolving
    val failed = transfer.status == TransferStatus.Error
    return TransferAffordances(
        showProgress = active,
        determinate = transfer.percent != null,
        canToggleHold = transfer.status != TransferStatus.Error,
        showManualSearch = failed,
        showRetry = failed,
        showClose = true,
    )
}

data class TransferToolbar(
    val waiting: Int,
    val failed: Int,
    val working: Boolean,
) {
    val visible: Boolean get() = waiting > 0 || failed > 0
    val showPauseResume: Boolean get() = waiting > 0
    val showRetryAll: Boolean get() = failed > 0
}

fun transferToolbarOf(transfers: Collection<Transfer>): TransferToolbar =
    TransferToolbar(
        waiting = transfers.count { it.status == TransferStatus.Queued && !it.held },
        failed = transfers.count { it.status == TransferStatus.Error },
        working = transfers.any { it.status == TransferStatus.Resolving || it.status == TransferStatus.Downloading },
    )

sealed interface ToolbarNote {
    data class Restored(
        val count: Int,
    ) : ToolbarNote

    data object PausedAfterCurrent : ToolbarNote

    data object Paused : ToolbarNote

    data class WaitingFor(
        val what: String,
    ) : ToolbarNote

    data object None : ToolbarNote
}

fun toolbarNoteOf(
    paused: Boolean,
    restored: Int,
    working: Boolean,
    heldBy: HeldReason?,
): ToolbarNote =
    when {
        paused && restored > 0 -> ToolbarNote.Restored(restored)
        paused && working -> ToolbarNote.PausedAfterCurrent
        paused -> ToolbarNote.Paused
        heldBy != null -> ToolbarNote.WaitingFor(heldBy.text)
        else -> ToolbarNote.None
    }

fun freshKeysOf(
    known: Set<String>?,
    now: Set<String>,
): Set<String> = if (known == null) emptySet() else now - known

fun isCurrentRow(
    rowTrack: Track,
    rowKey: String,
    current: Track?,
): Boolean {
    if (current == null) return false
    if (downloadKeyOf(current) == rowKey) return true
    return isSameSong(rowTrack.songRef(), current.songRef())
}

sealed interface LocalSummary {
    data class Tracks(
        val count: Int,
        val bytes: Long,
        val updating: Boolean,
    ) : LocalSummary

    data object NeedsPermission : LocalSummary

    data object Unsupported : LocalSummary

    data object Failed : LocalSummary

    data object Scanning : LocalSummary

    data object Default : LocalSummary
}

fun localSummaryOf(state: LocalMediaState): LocalSummary {
    val scanning = state.status == LocalScanStatus.Scanning || state.status == LocalScanStatus.Idle
    return when {
        state.tracks.isNotEmpty() ->
            LocalSummary.Tracks(state.tracks.size, state.tracks.sumOf { it.bytes }, updating = state.status == LocalScanStatus.Scanning)
        state.status == LocalScanStatus.Denied -> LocalSummary.NeedsPermission
        state.status == LocalScanStatus.Unsupported -> LocalSummary.Unsupported
        state.status == LocalScanStatus.Error -> LocalSummary.Failed
        scanning -> LocalSummary.Scanning
        else -> LocalSummary.Default
    }
}

data class LocalBody(
    val permission: Boolean,
    val unsupported: Boolean,
    val failed: Boolean,
    val scanningEmpty: Boolean,
    val readyEmpty: Boolean,
    val list: Boolean,
)

fun localBodyOf(state: LocalMediaState): LocalBody {
    val scanning = state.status == LocalScanStatus.Scanning || state.status == LocalScanStatus.Idle
    val empty = state.tracks.isEmpty()
    return LocalBody(
        permission = state.status == LocalScanStatus.Denied,
        unsupported = state.status == LocalScanStatus.Unsupported,
        failed = state.status == LocalScanStatus.Error,
        scanningEmpty = scanning && empty,
        readyEmpty = state.status == LocalScanStatus.Ready && empty,
        list = !empty,
    )
}

data class LocalMore(
    val next: Int,
    val remaining: Int,
)

fun localMoreOf(
    total: Int,
    shown: Int,
): LocalMore? = if (shown < total) LocalMore(minOf(LOCAL_PAGE_SIZE, total - shown), total - shown) else null

fun localRescanEnabled(status: LocalScanStatus): Boolean = status != LocalScanStatus.Denied && status != LocalScanStatus.Unsupported
