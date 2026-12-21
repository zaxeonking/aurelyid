package com.musicverse.app.cast

import com.musicverse.shared.cast.RawHttp
import com.musicverse.shared.cast.UpnpHttp
import com.musicverse.shared.cast.UpnpHttpResponse
import com.musicverse.shared.cast.UpnpUrl
import com.musicverse.shared.cast.UpnpUrls
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * HTTP/1.1 polos lewat [Socket] untuk bicara dengan pemutar DLNA. Sengaja BUKAN HttpURLConnection/OkHttp: itu
 * tunduk pada `network_security_config` (cleartext hanya 127.0.0.1), sedangkan pemutar rumah hanya melayani http://.
 * Soket mentah menjaga kebijakan itu tetap ketat untuk semua lalu lintas lain.
 *
 * Penjaga: hanya IPv4 jaringan lokal (10/8, 172.16/12, 192.168/16, 169.254/16) yang boleh dihubungi, jadi alamat dari
 * jaringan tak tepercaya tidak bisa membuat app mengirim permintaan ke internet atau ke loopback ponsel sendiri.
 * Jawaban dibatasi [RawHttp.MAX_RESPONSE_BYTES].
 */
class SocketUpnpHttp(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMs: Int = 3_000,
    private val readTimeoutMs: Int = 5_000,
    /** Perintah kendali (SetAVTransportURI/Play) sering baru dijawab TV setelah ia memeriksa URL audio: beri waktu lebih lama. */
    private val controlReadTimeoutMs: Int = 20_000,
) : UpnpHttp {
    override suspend fun get(url: String): UpnpHttpResponse? = exchange(url) { RawHttp.buildGet(it) }

    override suspend fun post(
        url: String,
        soapAction: String,
        body: String,
    ): UpnpHttpResponse? = exchange(url, if (soapAction.contains("#Get")) readTimeoutMs else controlReadTimeoutMs) { RawHttp.buildPost(it, soapAction, body) }

    private suspend fun exchange(
        url: String,
        readTimeout: Int = readTimeoutMs,
        build: (UpnpUrl) -> ByteArray,
    ): UpnpHttpResponse? =
        withContext(io) {
            val target = UpnpUrls.parse(url) ?: return@withContext null
            if (target.scheme != "http" || !UpnpUrls.isPrivateIpv4(target.host)) return@withContext null
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(target.host, target.port), connectTimeoutMs)
                    socket.soTimeout = readTimeout
                    val out = socket.getOutputStream()
                    out.write(build(target))
                    out.flush()
                    val input = socket.getInputStream()
                    val buffer = ByteArray(8 * 1024)
                    val collected = ByteArrayOutputStream()
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        collected.write(buffer, 0, n)
                        if (collected.size() > RawHttp.MAX_RESPONSE_BYTES) return@use null
                        if (RawHttp.isComplete(collected.toByteArray())) break
                    }
                    RawHttp.parseResponse(collected.toByteArray())
                }
            } catch (e: IOException) {
                null
            } catch (e: SecurityException) {
                null
            }
        }
}
