package id.my.aurely.app.download

import id.my.aurely.shared.data.dto.YoutubeVideoStreamDto
import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.download.run.VideoCompanionPort
import id.my.aurely.shared.domain.download.run.VideoFetch
import id.my.aurely.shared.domain.download.transfer.RangeProgress
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class VideoOffer(
    val title: String,
    val count: Int,
    val answer: CompletableDeferred<Boolean>,
)

class OfflineVideoStore(
    private val dir: File,
    private val scope: CoroutineScope,
    private val fetchStream: suspend (videoId: String) -> YoutubeVideoStreamDto?,
    private val notify: (ok: Boolean) -> Unit,
    private val awaitAllowed: suspend () -> Unit = {},
) : VideoCompanionPort {
    private val lock = Any()
    private val changeCounter = MutableStateFlow(0)

    val changes: StateFlow<Int> get() = changeCounter

    private fun files(ext: String): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(ext) }?.toList().orEmpty()

    private class Parsed(
        val videoId: String,
        val key: String,
        val width: Int,
        val height: Int,
    )

    private fun parse(file: File): Parsed? {
        val parts = file.nameWithoutExtension.split('@')
        if (parts.size != 3) return null
        val dims = parts[2].split('x')
        val w = dims.getOrNull(0)?.toIntOrNull() ?: return null
        val h = dims.getOrNull(1)?.toIntOrNull() ?: return null
        return Parsed(parts[0], parts[1], w, h)
    }

    private fun find(
        ext: String,
        match: (Parsed) -> Boolean,
    ): Pair<File, Parsed>? = files(ext).firstNotNullOfOrNull { f -> parse(f)?.takeIf(match)?.let { f to it } }

    fun has(videoId: String): Boolean = find(".mp4") { it.videoId == videoId } != null

    fun videoIdFor(track: Track): String? {
        val raw = track.id.value
        if (raw.startsWith(PODCAST_TRACK_PREFIX)) return raw.removePrefix(PODCAST_TRACK_PREFIX).ifBlank { null }
        val key = downloadKeyOf(track)
        return find(".mp4") { it.key == key || it.key == raw }?.second?.videoId
    }

    fun streamFor(videoId: String): YoutubeVideoStreamDto? {
        val (file, p) = find(".mp4") { it.videoId == videoId } ?: return null
        return YoutubeVideoStreamDto(
            url = file.toURI().toString(),
            width = p.width,
            height = p.height,
            mime = "video/mp4",
            userAgent = "",
            expiresAtMs = null,
        )
    }

    private fun wantedFile() = File(dir, "wanted.txt")

    private fun readWanted(): MutableSet<String> =
        runCatching { wantedFile().readLines().filter { it.isNotBlank() }.toMutableSet() }.getOrDefault(mutableSetOf())

    fun setWanted(keys: Collection<String>) {
        if (keys.isEmpty()) return
        synchronized(lock) {
            dir.mkdirs()
            val all = readWanted()
            all += keys
            runCatching { wantedFile().writeText(all.joinToString("\n")) }
        }
    }

    private fun clearWanted(key: String) {
        synchronized(lock) {
            val all = readWanted()
            if (all.remove(key)) runCatching { wantedFile().writeText(all.joinToString("\n")) }
        }
    }

    override fun planFor(
        track: Track,
        key: String,
    ): String? {
        val id =
            track.id.value
                .takeIf { it.startsWith(PODCAST_TRACK_PREFIX) }
                ?.removePrefix(PODCAST_TRACK_PREFIX)
                ?.ifBlank { null } ?: return null
        return if (synchronized(lock) { key in readWanted() }) id else null
    }

    override suspend fun fetch(
        videoId: String,
        key: String,
        progress: RangeProgress,
    ): VideoFetch =
        withContext(Dispatchers.IO) {
            try {
                find(".stage") { it.videoId == videoId && it.key == key }?.let { (file, _) ->
                    progress.onProgress(file.length(), file.length())
                    return@withContext VideoFetch.Done
                }
                awaitAllowed()
                val stream = fetchStream(videoId) ?: return@withContext VideoFetch.Unavailable
                dir.mkdirs()
                val part = File(dir, "$videoId@$key.part")
                part.delete()
                val total = copyInChunks(stream, part, progress)
                if (total <= 0L || part.length() != total) {
                    part.delete()
                    return@withContext VideoFetch.Failed.also { notify(false) }
                }
                val staged = File(dir, "$videoId@$key@${stream.width}x${stream.height}.stage")
                staged.delete()
                if (part.renameTo(staged)) {
                    VideoFetch.Done
                } else {
                    part.delete()
                    VideoFetch.Failed.also { notify(false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(false)
                VideoFetch.Failed
            }
        }

    override fun commit(
        videoId: String,
        key: String,
    ) {
        val staged = find(".stage") { it.videoId == videoId && it.key == key }
        if (staged != null) {
            val (file, p) = staged
            files(".mp4").filter { f -> parse(f)?.videoId == videoId }.forEach { it.delete() }
            val target = File(dir, "$videoId@$key@${p.width}x${p.height}.mp4")
            if (file.renameTo(target)) {
                changeCounter.value += 1
                notify(true)
            } else {
                file.delete()
                notify(false)
            }
        }
        clearWanted(key)
    }

    override fun discard(
        videoId: String,
        key: String,
    ) {
        files(".stage").filter { f -> parse(f)?.let { it.videoId == videoId && it.key == key } == true }.forEach { it.delete() }
        File(dir, "$videoId@$key.part").delete()
        clearWanted(key)
    }

    fun downloadAlone(
        videoId: String,
        key: String,
    ) {
        if (has(videoId)) return
        scope.launch(Dispatchers.IO) {
            val result = fetch(videoId, key) { _, _ -> }
            if (result == VideoFetch.Done) commit(videoId, key) else discard(videoId, key)
        }
    }

    private suspend fun copyInChunks(
        stream: YoutubeVideoStreamDto,
        part: File,
        progress: RangeProgress,
    ): Long {
        var offset = 0L
        var total = -1L
        var reportedAt = 0L
        FileOutputStream(part).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (total < 0L || offset < total) {
                awaitAllowed()
                val conn = URL(stream.url).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 15_000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", stream.userAgent)
                    conn.setRequestProperty("Range", "bytes=$offset-${offset + CHUNK_BYTES - 1}")
                    when (conn.responseCode) {
                        HttpURLConnection.HTTP_PARTIAL -> {
                            val size = conn.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                            if (size == null || size <= 0L) return 0L
                            total = size
                        }
                        HttpURLConnection.HTTP_OK -> {
                            if (offset != 0L) return 0L
                            total = conn.contentLengthLong.takeIf { it > 0L } ?: return 0L
                        }
                        else -> return 0L
                    }
                    if (offset == 0L) progress.onProgress(0L, total)
                    val before = offset
                    conn.inputStream.use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            currentCoroutineContext().ensureActive()
                            out.write(buffer, 0, n)
                            offset += n
                            if (offset - reportedAt >= REPORT_EVERY_BYTES) {
                                reportedAt = offset
                                progress.onProgress(offset, total)
                            }
                        }
                    }
                    if (offset == before) return 0L
                } finally {
                    conn.disconnect()
                }
            }
        }
        if (offset == total) progress.onProgress(total, total)
        return if (offset == total) total else 0L
    }

    fun removeForKey(key: String) {
        dir.listFiles()?.forEach { f ->
            if (f.name == "wanted.txt" || !f.isFile) return@forEach
            val owner =
                parse(f)?.key
                    ?: f.nameWithoutExtension.takeIf { f.name.endsWith(".part") }?.substringAfter('@', "")
            if (owner == key) runCatching { f.delete() }
        }
        clearWanted(key)
        changeCounter.value += 1
    }

    fun prune(keepKeys: Set<String>) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f ->
            if (f.name == "wanted.txt") return@forEach
            if (now - f.lastModified() < PRUNE_GRACE_MS) return@forEach
            if (f.name.endsWith(".part")) {
                f.delete()
                return@forEach
            }
            val p = parse(f)
            if (p == null || p.key !in keepKeys) f.delete()
        }
        changeCounter.value += 1
    }

    private companion object {
        const val CHUNK_BYTES = 4L * 1024L * 1024L
        const val REPORT_EVERY_BYTES = 256L * 1024L
        const val PRUNE_GRACE_MS = 24L * 60L * 60L * 1000L
    }
}
