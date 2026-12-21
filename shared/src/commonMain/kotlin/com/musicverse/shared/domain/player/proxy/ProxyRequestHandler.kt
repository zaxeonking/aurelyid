package com.musicverse.shared.domain.player.proxy

import com.musicverse.shared.core.network.NetworkStatus
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Tujuan tulis ke pemutar (soket pada Android). */
interface ProxyResponseWriter {
    suspend fun writeHead(head: ProxyHead)

    suspend fun write(bytes: ByteArray)

    suspend fun flush()
}

/**
 * Melayani SATU permintaan pemutar (`handle` legacy **[K]**) tanpa soket: urai -> buka potongan pertama -> kepala
 * -> salurkan antrean baca-depan. Pengecualian yang lolos (sumber menyerah di tengah, tulis gagal) berarti
 * "tutup koneksi ke pemutar"; pemanggil menelannya. Pembatalan menghentikan pengambil dan menutup sumber.
 */
class ProxyRequestHandler(
    private val sources: (String) -> ProxySource?,
    private val upstreamFor: (ProxySource) -> UpstreamPort,
    private val network: NetworkStatus,
) {
    suspend fun handle(
        requestLine: String,
        rangeHeader: String?,
        out: ProxyResponseWriter,
    ) {
        val request = ProxyHttp.parseRequestLine(requestLine)
        val source = request?.let { sources(it.token) }
        if (request == null || source == null) {
            out.writeHead(ProxyHttp.notFound())
            return
        }
        val range = ProxyHttp.parseRange(rangeHeader)
        val start = range?.start ?: 0L
        val upstream = upstreamFor(source)
        val opened =
            try {
                upstream.openOk(start, ProxyHttp.firstChunkEnd(start, range?.end), network)
            } catch (e: UpstreamStatusException) {
                out.writeHead(ProxyHttp.upstreamError(e.code))
                return
            } catch (e: UpstreamIoException) {
                out.writeHead(ProxyHttp.badGateway())
                return
            }
        var owned = true
        try {
            val total = ProxyHttp.totalLength(opened.status, opened.contentRange, opened.contentLength)
            // Sumber mengabaikan Range (200): lewati awal berkas sampai [start].
            if (opened.status == 200 && start > 0) skipFully(opened.body, start)
            val type = opened.contentType ?: ProxyHttp.DEFAULT_CONTENT_TYPE
            val isHead = request.method == "HEAD"
            when (val plan = ProxyHttp.plan(total, range, type)) {
                is ProxyPlan.Passthrough -> {
                    out.writeHead(ProxyHttp.headFor(plan))
                    if (!isHead) copyAll(opened.body, out)
                }
                is ProxyPlan.NotSatisfiable -> out.writeHead(ProxyHttp.headFor(plan))
                is ProxyPlan.Ranged -> {
                    out.writeHead(ProxyHttp.headFor(plan))
                    if (isHead) return
                    val pump = ProxyPump(upstream, network, opened, start, plan.length, plan.endFinal)
                    owned = false
                    coroutineScope {
                        val job = launch { pump.run() }
                        try {
                            relay(pump.channel, out)
                        } finally {
                            job.cancel()
                        }
                    }
                }
            }
        } finally {
            if (owned) opened.close()
        }
    }

    private suspend fun skipFully(
        body: UpstreamBody,
        count: Long,
    ) {
        var skipped = 0L
        while (skipped < count) {
            val n = body.skip(count - skipped)
            if (n <= 0) break
            skipped += n
        }
    }

    private suspend fun copyAll(
        body: UpstreamBody,
        out: ProxyResponseWriter,
    ) {
        val buf = ByteArray(ProxyTuning.READ_BUF_BYTES)
        while (true) {
            val n = body.read(buf, buf.size)
            if (n < 0) break
            out.write(buf.copyOf(n))
        }
        out.flush()
    }

    /** Antrean -> pemutar; flush hanya saat antrean kosong (jangan menahan data di buffer kecil) **[K]**. */
    private suspend fun relay(
        channel: ReceiveChannel<ByteArray>,
        out: ProxyResponseWriter,
    ) {
        while (true) {
            var result = channel.tryReceive()
            if (!result.isSuccess && !result.isClosed) {
                out.flush()
                result = channel.receiveCatching()
            }
            if (result.isSuccess) {
                out.write(result.getOrThrow())
                continue
            }
            result.exceptionOrNull()?.let { throw it } // sumber menyerah: isi antrean sudah habis
            out.flush()
            return
        }
    }
}
