package id.my.aurely.app.download

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.repository.DownloadRepository

class DownloadEraser(
    private val repository: DownloadRepository,
    private val discard: suspend (Download) -> Unit,
    private val discardVideo: (String) -> Unit = {},
) {
    suspend fun erase(keys: Set<String>): Int? {
        if (keys.isEmpty()) return 0
        return when (val removed = repository.removeDownloads(keys)) {
            is Outcome.Err -> null
            is Outcome.Ok -> {
                removed.value.forEach {
                    discard(it)
                    discardVideo(it.key)
                }
                removed.value.size
            }
        }
    }
}
