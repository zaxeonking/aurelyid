package id.my.aurely.shared.domain.player.proxy

import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.domain.audio.ResolvedAudio
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LocalStreamProxy(
    network: NetworkStatus,
    private val logger: Logger? = null,
    newToken: () -> String = { UUID.randomUUID().toString().replace("-", "") },
    nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val registry = ProxySourceRegistry(nowMs, newToken)
    private val handler =
        ProxyRequestHandler(
            sources = { token -> synchronized(registry) { registry.find(token) } },
            upstreamFor = { HttpUrlConnectionUpstream(it.url, it.userAgent) },
            network = network,
        )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null

    fun proxyUrlFor(audio: ResolvedAudio): String? =
        proxyUrl(audio.handoff?.directUrl ?: audio.streamUrl, audio.handoff?.userAgent)

    fun proxyUrl(
        url: String,
        userAgent: String?,
    ): String? {
        if (!ProxyHttp.isProxyable(url)) return null
        val port = ensureStarted() ?: return null
        val token = synchronized(registry) { registry.register(url, userAgent) }
        return ProxyHttp.localUrl(port, token)
    }

    private var lanServer: ServerSocket? = null

    fun lanUrlFor(
        audio: ResolvedAudio,
        peerHost: String,
    ): String? {
        val url = audio.handoff?.directUrl?.takeIf { it.isNotBlank() } ?: audio.streamUrl
        if (!ProxyHttp.isProxyable(url)) return null
        val ip = lanAddressFor(peerHost) ?: return null
        val port = ensureLanStarted() ?: return null
        val token = synchronized(registry) { registry.register(url, audio.handoff?.userAgent) }
        return "http://$ip:$port${ProxyHttp.PATH_PREFIX}$token"
    }

    private fun lanAddressFor(peerHost: String): String? {
        val candidates = ArrayList<String>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) addr.hostAddress?.let { candidates += it }
                }
            }
        } catch (e: IOException) {
            return null
        }
        val prefix = peerHost.substringBeforeLast('.', "")
        return candidates.firstOrNull { prefix.isNotEmpty() && it.substringBeforeLast('.', "") == prefix }
            ?: candidates.firstOrNull { it.startsWith("192.168.") || it.startsWith("10.") || Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(it) }
    }

    @Synchronized
    private fun ensureLanStarted(): Int? {
        lanServer?.let { return if (it.isClosed) null else it.localPort }
        return try {
            val s = ServerSocket(0, BACKLOG)
            lanServer = s
            val acceptor =
                Thread({
                    while (!s.isClosed) {
                        try {
                            val socket = s.accept()
                            scope.launch { serve(socket) }
                        } catch (e: IOException) {
                            break
                        }
                    }
                }, "mv-stream-lan")
            acceptor.isDaemon = true
            acceptor.start()
            s.localPort
        } catch (e: IOException) {
            logger?.warn("StreamProxy: failed to start LAN server", e)
            null
        }
    }

    @Synchronized
    private fun ensureStarted(): Int? {
        server?.let { return if (it.isClosed) null else it.localPort }
        return try {
            val s = ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1"))
            server = s
            val acceptor =
                Thread({
                    while (!s.isClosed) {
                        try {
                            val socket = s.accept()
                            scope.launch { serve(socket) }
                        } catch (e: IOException) {
                            break
                        }
                    }
                }, "mv-stream-proxy")
            acceptor.isDaemon = true
            acceptor.start()
            s.localPort
        } catch (e: IOException) {
            logger?.warn("StreamProxy: failed to start local server", e)
            null
        }
    }

    @Synchronized
    fun close() {
        try {
            server?.close()
            lanServer?.close()
        } catch (ignored: IOException) {
        }
        scope.cancel()
    }

    private suspend fun serve(socket: Socket) {
        try {
            socket.use { s ->
                s.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(s.getInputStream())
                val out = BufferedOutputStream(s.getOutputStream(), 32 * 1024)
                val requestLine = readLine(input) ?: return
                var range: String? = null
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.regionMatches(0, "range:", 0, 6, ignoreCase = true)) range = line.substring(6).trim()
                }
                handler.handle(requestLine, range, SocketWriter(out))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        var c: Int
        while (true) {
            c = input.read()
            if (c == -1 || c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
            if (sb.length > MAX_HEADER_LINE) throw IOException("header terlalu panjang")
        }
        return if (c == -1 && sb.isEmpty()) null else sb.toString()
    }

    private class SocketWriter(
        private val out: OutputStream,
    ) : ProxyResponseWriter {
        override suspend fun writeHead(head: ProxyHead) {
            out.write(head.toWire().toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }

        override suspend fun write(bytes: ByteArray) = out.write(bytes)

        override suspend fun flush() = out.flush()
    }

    private companion object {
        const val BACKLOG = 50
        const val SOCKET_TIMEOUT_MS = 30_000
        const val MAX_HEADER_LINE = 16 * 1024
    }
}
