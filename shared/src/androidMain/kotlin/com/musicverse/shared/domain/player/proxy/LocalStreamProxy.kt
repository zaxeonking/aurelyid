package com.musicverse.shared.domain.player.proxy

import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.domain.audio.ResolvedAudio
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

/**
 * Proxy HTTP lokal (hanya 127.0.0.1) sebagai CADANGAN mode langsung (Fase 12, irisan 12.3b; D12-4). Padanan
 * `StreamProxy.java` legacy **[K]**: meneruskan permintaan pemutar ke sumber dalam potongan <= 1 MB, baca-depan 4 MB,
 * menunggu jaringan dan menyambung dari byte terakhir. Pasangan terhubung: [proxyUrlFor] = hook
 * `Media3PlaybackEngine.proxyUrlFor`. Dipanggil dari thread utama; soket dilayani di `Dispatchers.IO`.
 *
 * Server dinyalakan malas pada pemakaian pertama. Butuh izin cleartext untuk 127.0.0.1
 * (`network_security_config.xml` di `androidApp`) **[I]**. Tidak dites otomatis (butuh soket/perangkat); logikanya
 * ada di [ProxyRequestHandler] yang dites di `commonTest`.
 */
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

    /** URL lokal untuk [audio], atau null (bukan http/https, atau server gagal menyala). */
    fun proxyUrlFor(audio: ResolvedAudio): String? =
        proxyUrl(audio.handoff?.directUrl ?: audio.streamUrl, audio.handoff?.userAgent)

    /**
     * URL lokal untuk [url] dengan [userAgent] (bukan http/https atau server gagal menyala = null). Dipakai juga oleh
     * resolver (18.3) sebelum membaca durasi: pasangan (url, userAgent) yang sama memakai ulang token lama, jadi
     * proxy mesin pemutar ([proxyUrlFor]) tidak menumpuk token. Aman dari thread mana pun.
     */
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

    /**
     * URL yang bisa dibuka pemutar LAIN di jaringan rumah (TV/speaker DLNA) untuk [audio]: alamat Wi-Fi ponsel + token
     * acak yang sama dengan proxy lokal. Pemutar DLNA umumnya hanya bisa `http://` biasa (bukan https googlevideo) dan
     * tidak membawa User-Agent yang diminta sumber, jadi ponsel menjadi perantara. Hanya URL yang didaftarkan lewat
     * token (tidak bisa ditebak) yang dilayani; server LAN baru menyala saat dipakai dan mati di [close].
     * Null = bukan http(s), alamat Wi-Fi ponsel tidak ketemu, atau server gagal menyala.
     */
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

    /** Alamat IPv4 ponsel yang satu jaringan dengan [peerHost] (3 oktet pertama sama), cadangan: alamat privat pertama. */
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
            val s = ServerSocket(0, BACKLOG) // semua antarmuka; hanya token terdaftar yang dilayani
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

    /** Menghentikan server dan semua koneksi aktif. Setelah ini [proxyUrlFor] mengembalikan null. */
    @Synchronized
    fun close() {
        try {
            server?.close()
            lanServer?.close()
        } catch (ignored: IOException) {
            // sudah tertutup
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
            // Pemutar menutup koneksi (seek/ganti lagu) atau sumber menyerah setelah semua percobaan: cukup ditutup.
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
