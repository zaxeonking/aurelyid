package com.musicverse.shared.domain.download.transfer

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.network.waitForOnline
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.player.proxy.UpstreamIoException
import com.musicverse.shared.domain.player.proxy.UpstreamOpened
import com.musicverse.shared.domain.player.proxy.UpstreamPort
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Padanan `Content-Range: bytes 10-19/100`: total di grup ketiga. */
private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)")

/** Laporan kemajuan; [total] <= 0 = belum diketahui. Dipanggil paling sering tiap [RangeTuning.REPORT_EVERY_MS]. */
fun interface RangeProgress {
    fun onProgress(
        bytes: Long,
        total: Long,
    )
}

/**
 * Pengunduh berkas yang BISA MELANJUTKAN, padanan `NativeDownloader.run` (Fase 16.4). Satu instance = satu lagu.
 *
 * Aturan yang dipertahankan dari legacy **[K]**:
 * - byte ditulis ke `.part` dan hanya bertambah; putus di tengah tidak membuang apa pun;
 * - putus/timeout/429/5xx: tunggu jaringan, jeda naik ([RangeTuning.BACKOFF]), minta ulang dari byte terakhir;
 *   kegagalan dihitung hanya bila TIDAK ada tambahan byte; lebih dari [RangeTuning.MAX_FAILS] = [RangeFailure.Network];
 * - sisa `.part` tanpa catatan ukuran, atau lebih besar dari catatan, dibuang (mulai dari awal);
 * - sumber mengabaikan Range (200): tulis ulang dari awal; total berbeda dari catatan: mulai dari awal SEKALI,
 *   kedua kalinya [RangeFailure.SourceChanged]; 416 diperlakukan serupa ([RangeFailure.Http] 416 pada kali kedua);
 * - 4xx lain (bukan 429) langsung [RangeFailure.Http].
 *
 * Pembatalan = pembatalan coroutine (bukan hasil `Failed`): penelepon yang membatalkan, `.part` dan catatannya
 * dibiarkan supaya bisa disambung. Padanan flag `CANCEL` per kunci legacy.
 */
class RangeDownloader(
    private val upstream: UpstreamPort,
    private val part: PartFile,
    private val network: NetworkStatus,
    private val clock: Clock,
    /**
     * Dipanggil SEBELUM tiap potongan (dan tiap sambungan setelah putus): bila syarat Wi-Fi/cas tidak terpenuhi lagi di tengah
     * unduhan, fungsi ini menunggu (suspend) sampai terpenuhi. `.part` dibiarkan, jadi unduhan menyambung dari byte terakhir.
     */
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

    /** Putus/5xx/429 sebuah potongan: dihitung, ditunggu, diulang. */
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
                    // Sumber mengabaikan Range dan mengirim seluruh berkas: tulis ulang dari awal.
                    serverTotal = o.contentLength
                    if (have > 0) have = part.truncate()
                }

                if (serverTotal > 0 && total > 0 && serverTotal != total) {
                    // Berkas di sumber berbeda dari yang tadi diunduh sebagian: jangan menyambung dua berkas.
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
                        fails = 0 // ada kemajuan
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
                    finished = true // total tak diketahui: potongan lebih pendek dari yang diminta = ujung berkas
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

    /** Kemajuan sejak awal potongan menghapus hitungan (`now > startHave` legacy), lalu menghitung kegagalan ini. */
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
        // Hasil yang sudah masuk tetap di .part; tunggu jaringan lalu lanjut dari byte terakhir.
        if (!network.waitForOnline(RangeTuning.NET_WAIT_MS, RangeTuning.NET_POLL_MS)) {
            throw Fail(RangeFailure.Network("No network connection."))
        }
        delay(RangeTuning.BACKOFF.delayAfterFailureMs(fails))
    }
}
