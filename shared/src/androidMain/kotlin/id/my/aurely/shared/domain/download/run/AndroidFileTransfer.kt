package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.download.transfer.DownloadFolder
import id.my.aurely.shared.domain.download.transfer.RangeDownloadResult
import id.my.aurely.shared.domain.download.transfer.RangeDownloader
import id.my.aurely.shared.domain.download.transfer.RangeFailure
import id.my.aurely.shared.domain.download.transfer.RangeProgress
import id.my.aurely.shared.domain.download.transfer.downloadUpstream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidFileTransfer(
    private val folder: DownloadFolder,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val gate: suspend () -> Unit = {},
) : FileTransferPort {
    override suspend fun download(
        key: String,
        url: String,
        userAgent: String?,
        progress: RangeProgress?,
    ): RangeDownloadResult {
        val part =
            folder.partFile(key)
                ?: return RangeDownloadResult.Failed(RangeFailure.Io("Invalid download key."))
        return RangeDownloader(downloadUpstream(url, userAgent.orEmpty()), part, network, clock, gate).download(progress)
    }

    override suspend fun deletePart(key: String) {
        withContext(io) { folder.deletePart(key) }
    }
}
