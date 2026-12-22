package id.my.aurely.shared.domain.download.finish

interface AudioFilePort {
    suspend fun sniff(path: String): AudioContainer?

    suspend fun sizeOf(path: String): Long

    suspend fun probeDurationSeconds(path: String): Double?

    suspend fun deletePartFiles(path: String)
}

interface CoverPort {
    suspend fun save(
        url: String,
        path: String,
    ): Boolean
}

fun interface PublicCopyPort {
    suspend fun copy(
        path: String,
        displayName: String,
        mime: String,
    ): String?
}

class FinalizeRequest(
    val partPath: String,
    val finalPath: String,
    val container: AudioContainer,
    val tags: AudioTags,
    val coverPath: String?,
    val metaPath: String?,
    val metaJson: String?,
    val exportName: String?,
)

sealed interface FinalizeOutcome {
    data class Done(
        val bytes: Long,
        val tagged: Boolean,
        val exported: Boolean,
        val exportError: String?,
    ) : FinalizeOutcome

    data object NotAudio : FinalizeOutcome

    data class Failed(
        val message: String,
    ) : FinalizeOutcome
}

fun interface AudioFinalizerPort {
    suspend fun finalize(request: FinalizeRequest): FinalizeOutcome
}
