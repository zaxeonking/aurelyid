package id.my.aurely.shared.domain.download.transfer

import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.network.waitForOnline
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.player.proxy.UpstreamIoException
import id.my.aurely.shared.domain.player.proxy.UpstreamOpened
import id.my.aurely.shared.domain.player.proxy.UpstreamPort
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)")

fun interface RangeProgress {
    fun onProgress(
        bytes: Long,
        total: Long,
    )
}

class RangeDownloader(
    private val upstream: UpstreamPort,
    private val part: PartFile,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val gate: suspend () -> Unit = {},
) {
    suspend fun download(progress: RangeProgress? = null): RangeDownloadResult =
        try {
            run(progress)
        } catch (e: PartFileException) {
            RangeDownloadResult.Failed(RangeFailure.Io(e.message ?: "The temporary file cannot be written."))
        } catch (e: Fail) {
            RangeDownloadResult.Failed(e.failure)
        }

    private class Fail(
        val failure: RangeFailure,
    ) : Exception(failure.message)

    private class Transient(
        message: String,
    ) : Exception(message)

    @Suppress("CyclomaticComplexMethod", "LongMethod", "ReturnCount")
    private suspend fun run(progress: RangeProgress?): RangeDownloadResult {
        var total = part.readTotal()
        var have = part.length()
        if (have > 0 && total <= 0) have = part.truncate()
        if (total > 0 && have > total) have = part.truncate()
        val resumed = have > 0

        var fails = 0
        var resetUsed = false
        var lastReport = Long.MIN_VALUE
        if (progress != null && have > 0) progress.onProgress(have, total)

        while (true) {
            coroutineContext.ensureActive()
            have = part.length()
            if (total > 0 && have >= total) break
            gate()

            val startHave = have
            var to = have + RangeTuning.RANGE_CHUNK - 1
            if (total > 0) to = minOf(to, total - 1)
            val requested = to - have + 1
            var finished = false
            var opened: UpstreamOpened? = null
            try {
                val o = upstream.open(have, to).also { opened = it }
                val code = o.status

                if (code == 416) {
                    if (total > 0 && have >= total) break
                    if (resetUsed) throw Fail(RangeFailure.Http(416, "The source rejected the range request."))
                    resetUsed = true
                    part.truncate()
                    total = -1
                    part.clearTotal()
                    continue
                }
                if (code != 200 && code != 206) {
                    if (code == 429 || code >= 500) throw Transient("HTTP $code")
                    throw Fail(RangeFailure.Http(code, "The source rejected the download (HTTP $code)."))
                }

                var serverTotal = -1L
                if (code == 206) {
                    val match = CONTENT_RANGE.find(o.contentRange.orEmpty())
                    if (match != null) serverTotal = match.groupValues[3].toLongOrNull() ?: -1L
                } else {
                    serverTotal = o.contentLength
                    if (have > 0) have = part.truncate()
                }

                if (serverTotal > 0 && total > 0 && serverTotal != total) {
                    if (resetUsed) throw Fail(RangeFailure.SourceChanged("The file size at the source changed."))
                    resetUsed = true
                    part.truncate()
                    total = serverTotal
                    part.writeTotal(total)
                    continue
                }
                if (serverTotal > 0 && total <= 0) {
                    total = serverTotal
                    part.writeTotal(total)
                }

                var chunkBytes = 0L
                val sink = part.openAppend()
                try {
                    val buf = ByteArray(RangeTuning.READ_BUF_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n =
                            try {
                                o.body.read(buf, buf.size)
                            } catch (e: UpstreamIoException) {
                                throw Transient(e.message ?: "putus")
                            }
                        if (n < 0) break
                        sink.write(buf, n)
                        have += n
                        chunkBytes += n
                        fails = 0
                        val now = clock.nowMs()
                        val due = lastReport == Long.MIN_VALUE || now - lastReport >= RangeTuning.REPORT_EVERY_MS
                        if (progress != null && due) {
                            lastReport = now
                            progress.onProgress(have, total)
                        }
                    }
                } finally {
                    sink.close()
                }

                if (code == 200) {
                    if (total > 0 && have < total) throw Transient("Download was cut off ($have of $total bytes).")
                    finished = true
                } else if (total <= 0 && chunkBytes < requested) {
                    finished = true
                }
            } catch (e: Fail) {
                throw e
            } catch (e: PartFileException) {
                throw e
            } catch (e: Transient) {
                fails = countFailure(fails, startHave)
                waitBeforeRetry(fails, e.message)
                continue
            } catch (e: UpstreamIoException) {
                fails = countFailure(fails, startHave)
                waitBeforeRetry(fails, e.message)
                continue
            } finally {
                opened?.close()
            }
            if (finished) break
        }

        val size = part.length()
        progress?.onProgress(size, if (total > 0) total else size)
        part.clearTotal()
        return RangeDownloadResult.Done(bytes = size, total = if (total > 0) total else size, resumed = resumed)
    }

    private suspend fun countFailure(
        fails: Int,
        startHave: Long,
    ): Int = (if (part.length() > startHave) 0 else fails) + 1

    private suspend fun waitBeforeRetry(
        fails: Int,
        detail: String?,
    ) {
        if (fails > RangeTuning.MAX_FAILS) {
            throw Fail(RangeFailure.Network("The connection keeps dropping: ${detail.orEmpty()}"))
        }
        if (!network.waitForOnline(RangeTuning.NET_WAIT_MS, RangeTuning.NET_POLL_MS)) {
            throw Fail(RangeFailure.Network("No network connection."))
        }
        delay(RangeTuning.BACKOFF.delayAfterFailureMs(fails))
    }
}
