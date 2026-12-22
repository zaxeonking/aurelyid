package id.my.aurely.shared.domain.download.finish

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_EMBEDDED_COVER_BYTES = 8L * 1024L * 1024L

class AndroidAudioFinalizer(
    private val root: File,
    private val publicCopy: PublicCopyPort? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AudioFinalizerPort {
    override suspend fun finalize(request: FinalizeRequest): FinalizeOutcome {
        val step = withContext(io) { finishFiles(request) }
        if (step !is Step.Moved) return (step as Step.Stopped).outcome
        val copyError =
            if (request.exportName != null) {
                publicCopy?.copy(request.finalPath, request.exportName, request.container.mime)
                    ?: if (publicCopy == null) "Copying to the Music folder is not available." else null
            } else {
                null
            }
        return FinalizeOutcome.Done(
            bytes = step.bytes,
            tagged = step.tagged,
            exported = request.exportName != null && copyError == null,
            exportError = copyError,
        )
    }

    private sealed interface Step {
        class Moved(
            val bytes: Long,
            val tagged: Boolean,
        ) : Step

        class Stopped(
            val outcome: FinalizeOutcome,
        ) : Step
    }

    private fun failed(message: String): Step = Step.Stopped(FinalizeOutcome.Failed(message))

    @Suppress("ReturnCount")
    private fun finishFiles(request: FinalizeRequest): Step {
        val part = resolveSafe(root, request.partPath)?.takeIf { it.isFile }
        val dest = resolveSafe(root, request.finalPath)
        if (part == null || dest == null) return failed("Invalid download parameters or file.")

        if (sniffFile(part) == null) return Step.Stopped(FinalizeOutcome.NotAudio)

        var tagged = false
        try {
            tagged = AudioTagWriter.tag(part, request.container, tagsWithCover(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
        } catch (e: RuntimeException) {
        }

        val parent = dest.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            return failed("The destination folder cannot be created.")
        }
        try {
            moveReplace(part, dest)
        } catch (e: IOException) {
            return failed("Failed to finish the download: ${e.message}")
        }
        val partMeta = File(part.path + ".meta")
        if (partMeta.exists() && !partMeta.delete()) partMeta.deleteOnExit()

        writeJournal(request)
        return Step.Moved(dest.length(), tagged)
    }

    private fun tagsWithCover(request: FinalizeRequest): AudioTags {
        val t = request.tags
        val cover = resolveSafe(root, request.coverPath)?.takeIf { it.isFile && it.length() < MAX_EMBEDDED_COVER_BYTES }
        return if (cover == null) t else AudioTags(t.title, t.artist, t.album, cover.readBytes())
    }

    private fun writeJournal(request: FinalizeRequest) {
        val json = request.metaJson ?: return
        val file = resolveSafe(root, request.metaPath) ?: return
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            FileOutputStream(tmp).use { it.write(json.toByteArray(Charsets.UTF_8)) }
            moveReplace(tmp, file)
        } catch (ignored: IOException) {
        }
    }

    private fun sniffFile(file: File): AudioContainer? {
        val header = ByteArray(SNIFF_HEADER_BYTES)
        val n =
            try {
                FileInputStream(file).use { it.read(header) }
            } catch (e: IOException) {
                return null
            }
        return sniffAudioContainer(header, n)
    }
}
