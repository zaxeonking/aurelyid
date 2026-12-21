package com.musicverse.shared.cast

/** Pemutar media UPnP/DLNA yang bisa dikendalikan. [id] = UDN (cadangan: alamat dokumen deskripsi). */
data class RendererDevice(
    val id: String,
    val name: String,
    val location: String,
    val avTransportControlUrl: String,
    val avTransportServiceType: String,
)

/** Pembaca dokumen deskripsi perangkat UPnP (`device.xml`). */
object UpnpDescription {
    private const val MAX_NAME = 60

    /**
     * Urai deskripsi dari [location]. Null bila bukan MediaRenderer, tanpa layanan AVTransport, atau alamatnya
     * mencurigakan: alamat deskripsi dan alamat kendali harus berupa IPv4 jaringan lokal dengan host yang SAMA
     * (perangkat di LAN tak boleh mengarahkan app ke host lain).
     */
    fun parse(
        xml: String,
        location: String,
    ): RendererDevice? {
        val loc = UpnpUrls.parse(location) ?: return null
        if (loc.scheme != "http" || !UpnpUrls.isPrivateIpv4(loc.host)) return null
        if (UpnpXml.blocks(xml, "deviceType").none { it.contains("MediaRenderer") }) return null
        val service =
            UpnpXml.blocks(xml, "service").firstOrNull { UpnpXml.text(it, "serviceType")?.contains(":service:AVTransport:") == true }
                ?: return null
        val serviceType = UpnpXml.text(service, "serviceType") ?: return null
        val control = UpnpXml.text(service, "controlURL") ?: return null
        val base = UpnpXml.text(xml, "URLBase")?.takeIf { UpnpUrls.parse(it)?.host == loc.host } ?: location
        val controlUrl = UpnpUrls.resolve(base, control) ?: return null
        val ctl = UpnpUrls.parse(controlUrl) ?: return null
        if (ctl.scheme != "http" || ctl.host != loc.host) return null
        val name =
            (UpnpXml.text(xml, "friendlyName") ?: UpnpXml.text(xml, "modelName") ?: loc.host)
                .take(MAX_NAME)
        val id = UpnpXml.text(xml, "UDN") ?: location
        return RendererDevice(id, name, location, controlUrl, serviceType)
    }
}
