package id.my.aurely.shared.domain.player.proxy

import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.network.waitForOnline
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

internal suspend fun UpstreamPort.openOk(
    from: Long,
    to: Long,
    network: NetworkStatus,
): UpstreamOpened {
    var last: Exception? = null
    for (attempt in 1..ProxyTuning.MAX_FAILS) {
        try {
            val opened = open(from, to)
            if (opened.status == 200 || opened.status == 206) return opened
            opened.close()
            if (opened.status == 429 || opened.status >= 500) {
                last = UpstreamIoException("HTTP ${opened.status}")
            } else {
                throw UpstreamStatusException(opened.status)
            }
        } catch (e: UpstreamStatusException) {
            throw e
        } catch (e: UpstreamIoException) {
            last = e
        }
        if (!network.waitForOnline(ProxyTuning.NET_WAIT_MS, ProxyTuning.NET_POLL_MS)) break
        delay(ProxyTuning.BACKOFF.delayAfterFailureMs(attempt))
    }
    throw last ?: UpstreamIoException("source unreachable")
}

internal class ProxyPump(
    private val upstream: UpstreamPort,
    private val network: NetworkStatus,
    first: UpstreamOpened,
    startPos: Long,
    length: Long,
    private val endFinal: Long,
) {
    val channel = Channel<ByteArray>(ProxyTuning.READAHEAD_BUFS)

    private var current: UpstreamOpened? = first
    private var pos = startPos
    private var remaining = length
    private var fails = 0

    suspend fun run() {
        try {
            loop()
            channel.close()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            channel.close(e)
        } finally {
            current?.close()
            current = null
        }
    }

    private suspend fun loop() {
        while (remaining > 0) {
            val open = current ?: openNext()?.also { current = it } ?: continue
            val done = drain(open.body, remaining)
            remaining -= done
            pos += done
            open.close()
            current = null
            if (done > 0) {
                fails = 0
            } else if (remaining > 0) {
                if (++fails > ProxyTuning.MAX_FAILS) throw UpstreamIoException("sumber putus berulang")
                if (!waitNetwork()) throw UpstreamIoException("no network connection")
                delay(ProxyTuning.BACKOFF.delayAfterFailureMs(fails))
            }
        }
    }

    private suspend fun waitNetwork(): Boolean = network.waitForOnline(ProxyTuning.NET_WAIT_MS, ProxyTuning.NET_POLL_MS)

    private suspend fun openNext(): UpstreamOpened? {
        try {
            val next = upstream.openOk(pos, minOf(endFinal, pos + ProxyHttp.CHUNK_BYTES - 1), network)
            if (next.status != 206) {
                next.close()
                throw UpstreamIoException("potongan berikutnya ditolak: ${next.status}")
            }
            return next
        } catch (e: UpstreamStatusException) {
            throw e
        } catch (e: UpstreamIoException) {
            if (++fails > ProxyTuning.MAX_FAILS || !waitNetwork()) throw e
            delay(ProxyTuning.BACKOFF.delayAfterFailureMs(fails))
            return null
        }
    }

    private suspend fun drain(
        body: UpstreamBody,
        limit: Long,
    ): Long {
        val buf = ByteArray(ProxyTuning.READ_BUF_BYTES)
        var done = 0L
        while (done < limit) {
            val want = minOf(buf.size.toLong(), limit - done).toInt()
            val t0 = TimeSource.Monotonic.markNow()
            val n =
                try {
                    body.read(buf, want)
                } catch (e: UpstreamIoException) {
                    break
                }
            if (n < 0) break
            PlaybackBandwidthMeter.recordSample(n.toLong(), t0.elapsedNow().inWholeNanoseconds)
            channel.send(buf.copyOf(n))
            done += n
        }
        return done
    }
}
