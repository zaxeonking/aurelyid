package com.musicverse.shared.cast

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/** Kunci baru: pemutar DLNA/UPnP terakhir yang dipilih pengguna (objek JSON). */
const val CAST_DEVICE_KEY: String = "mv2:cast-device:v1"

/** Teks JSON untuk disimpan. */
fun savedRendererText(device: RendererDevice): String =
    buildJsonObject {
        put("id", JsonPrimitive(device.id))
        put("name", JsonPrimitive(device.name))
        put("location", JsonPrimitive(device.location))
        put("control", JsonPrimitive(device.avTransportControlUrl))
        put("service", JsonPrimitive(device.avTransportServiceType))
    }.toString()

/**
 * Baca pemutar tersimpan. Data rusak = null. Alamatnya diperiksa ulang seperti [UpnpDescription.parse] (http, IPv4
 * lokal, host deskripsi = host kendali), karena yang tersimpan bisa saja berubah/rusak dan app akan mengirim
 * permintaan ke alamat itu.
 */
fun parseSavedRenderer(raw: String?): RendererDevice? {
    if (raw == null) return null
    val obj =
        try {
            Json.parseToJsonElement(raw) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
    fun field(name: String): String? = (obj[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
    val id = field("id") ?: return null
    val name = field("name") ?: return null
    val location = field("location") ?: return null
    val control = field("control") ?: return null
    val service = field("service") ?: return null
    val loc = UpnpUrls.parse(location) ?: return null
    val ctl = UpnpUrls.parse(control) ?: return null
    if (loc.scheme != "http" || ctl.scheme != "http") return null
    if (!UpnpUrls.isPrivateIpv4(loc.host) || ctl.host != loc.host) return null
    if (!service.contains(":service:AVTransport:")) return null
    return RendererDevice(id, name, location, control, service)
}

/** Simpan/baca/hapus pilihan pemutar di [KeyValueStore]. */
class SavedRendererStore(
    private val store: KeyValueStore,
) {
    suspend fun load(): RendererDevice? = parseSavedRenderer(store.get(CAST_DEVICE_KEY))

    suspend fun save(device: RendererDevice?) {
        if (device == null) store.remove(CAST_DEVICE_KEY) else store.set(CAST_DEVICE_KEY, savedRendererText(device))
    }
}
