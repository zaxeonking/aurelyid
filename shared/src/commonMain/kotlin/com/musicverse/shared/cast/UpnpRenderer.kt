package com.musicverse.shared.cast

/** Klien satu pemutar UPnP: tiap pemanggilan = satu aksi SOAP AVTransport. Mengembalikan false/null saat gagal. */
class UpnpRenderer(
    val device: RendererDevice,
    private val http: UpnpHttp,
) {
    private val service get() = device.avTransportServiceType

    private suspend fun call(
        action: String,
        body: String,
    ): UpnpHttpResponse? =
        http
            .post(device.avTransportControlUrl, UpnpSoap.soapActionHeader(service, action), body)
            ?.takeIf { it.status in 200..299 }

    suspend fun setUri(
        uri: String,
        meta: UpnpTrackMeta?,
        mime: String,
    ): Boolean = call("SetAVTransportURI", UpnpSoap.setUri(service, uri, meta, mime)) != null

    suspend fun play(): Boolean = call("Play", UpnpSoap.play(service)) != null

    suspend fun pause(): Boolean = call("Pause", UpnpSoap.pause(service)) != null

    suspend fun stop(): Boolean = call("Stop", UpnpSoap.stop(service)) != null

    suspend fun seek(seconds: Double): Boolean = call("Seek", UpnpSoap.seek(service, seconds)) != null

    suspend fun position(): UpnpPosition? =
        call("GetPositionInfo", UpnpSoap.getPositionInfo(service))?.let { UpnpSoap.parsePositionInfo(it.body) }

    suspend fun transportState(): UpnpTransportState? =
        call("GetTransportInfo", UpnpSoap.getTransportInfo(service))?.let { UpnpSoap.parseTransportState(it.body) }
}
