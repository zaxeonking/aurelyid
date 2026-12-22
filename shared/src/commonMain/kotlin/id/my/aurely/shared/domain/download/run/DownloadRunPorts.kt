package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.download.DownloadQuality
import id.my.aurely.shared.domain.download.QueueEffect
import id.my.aurely.shared.domain.download.transfer.RangeDownloadResult
import id.my.aurely.shared.domain.download.transfer.RangeProgress
import id.my.aurely.shared.domain.track.Track

class DownloadSourceRequest(
    val track: Track,
    val avoid: Set<AudioSourceId>,
    val quality: DownloadQuality,
    val thirdPartyFallback: Boolean,
)

class ResolvedDownloadSource(
    val url: String,
    val userAgent: String?,
    val source: AudioSourceId?,
    val remoteSeconds: Double?,
    val coverUrl: String?,
    val manual: Boolean = false,
) {
    override fun toString(): String = "ResolvedDownloadSource(source=$source, remoteSeconds=$remoteSeconds)"
}

enum class SourceFailureKind {
    NoAudio,

    ClipOnly,

    Transient,
}

sealed interface DownloadSourceResult {
    data class Found(
        val source: ResolvedDownloadSource,
    ) : DownloadSourceResult

    data class Failed(
        val kind: SourceFailureKind,
        val message: String,
    ) : DownloadSourceResult
}

fun interface DownloadSourceResolver {
    suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult
}

object UnavailableDownloadResolver : DownloadSourceResolver {
    const val MESSAGE: String = "The download source is not available in this version."

    override suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult =
        DownloadSourceResult.Failed(SourceFailureKind.NoAudio, MESSAGE)
}

interface FileTransferPort {
    suspend fun download(
        key: String,
        url: String,
        userAgent: String?,
        progress: RangeProgress?,
    ): RangeDownloadResult

    suspend fun deletePart(key: String)
}

fun interface DownloadConditionsReader {
    suspend fun read(): DownloadConditions
}

data class DownloadConditions(
    val cellular: Boolean,
    val unplugged: Boolean,
)

fun interface DownloadNotifier {
    fun show(notification: QueueEffect.Notify)
}

fun interface NotificationPermissionPort {
    suspend fun requestOnce()
}

fun interface DownloadLyricsSaver {
    suspend fun save(
        track: Track,
        key: String,
    )
}

object NoDownloadLyrics : DownloadLyricsSaver {
    override suspend fun save(
        track: Track,
        key: String,
    ) = Unit
}

enum class VideoFetch {
    Done,

    Unavailable,

    Failed,
}

interface VideoCompanionPort {
    fun planFor(
        track: Track,
        key: String,
    ): String?

    suspend fun fetch(
        videoId: String,
        key: String,
        progress: RangeProgress,
    ): VideoFetch

    fun commit(
        videoId: String,
        key: String,
    )

    fun discard(
        videoId: String,
        key: String,
    )
}
