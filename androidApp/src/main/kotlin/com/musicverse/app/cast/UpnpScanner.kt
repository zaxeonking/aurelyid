package com.musicverse.app.cast

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.musicverse.shared.cast.RendererDevice
import com.musicverse.shared.cast.Ssdp
import com.musicverse.shared.cast.SsdpResponse
import com.musicverse.shared.cast.UpnpDescription
import com.musicverse.shared.cast.UpnpHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Mencari pemutar DLNA/UPnP di jaringan: kirim M-SEARCH SSDP ke 239.255.255.250:1900, kumpulkan balasan unicast,
 * lalu ambil dokumen deskripsi tiap balasan lewat [http]. Butuh izin `CHANGE_WIFI_MULTICAST_STATE` (otomatis diberikan);
 * `MulticastLock` ditahan hanya selama pencarian karena menguras baterai.
 *
 * Belum ada: memilih jaringan Wi-Fi secara eksplisit saat data seluler juga aktif **[I]**.
 */
class UpnpScanner(
    context: Context,
    private val http: UpnpHttp,
) {
    private val app = context.applicationContext

    suspend fun scan(durationMs: Long = SCAN_MS): List<RendererDevice> {
        val responses = discover(durationMs)
        return coroutineScope {
            responses
                .map { response -> async { describe(response) } }
                .awaitAll()
                .filterNotNull()
                .distinctBy { it.id }
                .sortedBy { it.name.lowercase() }
        }
    }

    private suspend fun describe(response: SsdpResponse): RendererDevice? {
        val reply = http.get(response.location) ?: return null
        if (reply.status != 200) return null
        return UpnpDescription.parse(reply.body, response.location)
    }

    private suspend fun discover(durationMs: Long): List<SsdpResponse> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, SsdpResponse>()
            val lock =
                try {
                    app.getSystemService(WifiManager::class.java)?.createMulticastLock("musicverse-ssdp")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                } catch (e: SecurityException) {
                    null
                }
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = RECEIVE_SLICE_MS
                    val group = InetAddress.getByName(Ssdp.MULTICAST_HOST)
                    val deadline = SystemClock.elapsedRealtime() + durationMs
                    var nextSend = 0L
                    val buffer = ByteArray(2048)
                    while (SystemClock.elapsedRealtime() < deadline) {
                        ensureActive()
                        val now = SystemClock.elapsedRealtime()
                        if (now >= nextSend) {
                            // UDP bisa hilang: kirim ulang tiap RESEND_MS selama pencarian.
                            for (target in Ssdp.SEARCH_TARGETS) {
                                val bytes = Ssdp.mSearch(target).toByteArray(Charsets.US_ASCII)
                                socket.send(DatagramPacket(bytes, bytes.size, group, Ssdp.PORT))
                            }
                            nextSend = now + RESEND_MS
                        }
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                        } catch (e: SocketTimeoutException) {
                            continue
                        }
                        Ssdp.parseResponse(String(packet.data, 0, packet.length, Charsets.UTF_8))?.let {
                            if (found.size < MAX_DEVICES) found.putIfAbsent(it.location, it)
                        }
                    }
                }
            } catch (e: IOException) {
                // Tanpa Wi-Fi atau soket gagal: kembalikan yang sudah terkumpul (mungkin kosong).
            } finally {
                lock?.let { if (it.isHeld) it.release() }
            }
            found.values.toList()
        }

    companion object {
        const val SCAN_MS = 4_000L
        private const val RECEIVE_SLICE_MS = 500
        private const val RESEND_MS = 1_500L
        private const val MAX_DEVICES = 32
    }
}
