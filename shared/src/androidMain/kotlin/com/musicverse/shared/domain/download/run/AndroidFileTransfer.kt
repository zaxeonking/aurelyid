package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.download.transfer.DownloadFolder
import com.musicverse.shared.domain.download.transfer.RangeDownloadResult
import com.musicverse.shared.domain.download.transfer.RangeDownloader
import com.musicverse.shared.domain.download.transfer.RangeFailure
import com.musicverse.shared.domain.download.transfer.RangeProgress
import com.musicverse.shared.domain.download.transfer.downloadUpstream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [FileTransferPort] di atas [RangeDownloader] (16.4): satu pengunduh per panggilan, berkas sementara di
 * [DownloadFolder]. Kunci tak sah (bukan huruf/angka/`_`/`-`) = [RangeFailure.Io], tidak pernah menjadi jalur berkas.
 */
class AndroidFileTransfer(
    private val folder: DownloadFolder,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Menunggu sampai syarat Wi-Fi/cas terpenuhi; dipanggil sebelum tiap potongan unduhan. */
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
