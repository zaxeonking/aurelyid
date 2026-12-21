package com.musicverse.shared.cast

/** Detail lagu untuk DIDL-Lite (yang ditampilkan TV/speaker). Semua teks di-escape saat disusun. */
data class UpnpTrackMeta(
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val coverUrl: String? = null,
)

/** Posisi dan durasi dari `GetPositionInfo`; null = perangkat tidak melaporkan. */
data class UpnpPosition(
    val positionSeconds: Double?,
    val durationSeconds: Double?,
)

enum class UpnpTransportState { Playing, Paused, Stopped, Transitioning, NoMedia, Unknown }

/** Penyusun dan pembaca pesan SOAP layanan AVTransport. Murni. */
object UpnpSoap {
    fun soapActionHeader(
        serviceType: String,
        action: String,
    ): String = "\"$serviceType#$action\""

    fun envelope(
        serviceType: String,
        action: String,
        args: List<Pair<String, String>>,
    ): String {
        val body = args.joinToString("") { (name, value) -> "<$name>${UpnpXml.escape(value)}</$name>" }
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"${UpnpXml.escape(serviceType)}\">$body</u:$action></s:Body></s:Envelope>"
    }

    fun setUri(
        serviceType: String,
        uri: String,
        meta: UpnpTrackMeta?,
        mime: String,
    ): String =
        envelope(
            serviceType,
            "SetAVTransportURI",
            listOf("InstanceID" to "0", "CurrentURI" to uri, "CurrentURIMetaData" to didl(uri, meta, mime)),
        )

    fun play(serviceType: String): String = envelope(serviceType, "Play", listOf("InstanceID" to "0", "Speed" to "1"))

    fun pause(serviceType: String): String = envelope(serviceType, "Pause", listOf("InstanceID" to "0"))

    fun stop(serviceType: String): String = envelope(serviceType, "Stop", listOf("InstanceID" to "0"))

    fun seek(
        serviceType: String,
        seconds: Double,
    ): String =
        envelope(
            serviceType,
            "Seek",
            listOf("InstanceID" to "0", "Unit" to "REL_TIME", "Target" to formatTime(seconds)),
        )

    fun getPositionInfo(serviceType: String): String = envelope(serviceType, "GetPositionInfo", listOf("InstanceID" to "0"))

    fun getTransportInfo(serviceType: String): String = envelope(serviceType, "GetTransportInfo", listOf("InstanceID" to "0"))

    /** DIDL-Lite satu butir lagu; dikirim sebagai `CurrentURIMetaData` (di-escape lagi oleh [envelope]). */
    fun didl(
        uri: String,
        meta: UpnpTrackMeta?,
        mime: String,
    ): String {
        val title = meta?.title?.takeIf { it.isNotBlank() } ?: "MusicVerse"
        return buildString {
            append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" ")
            append("xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            append("xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
            append("<item id=\"0\" parentID=\"-1\" restricted=\"1\">")
            append("<dc:title>").append(UpnpXml.escape(title)).append("</dc:title>")
            append("<upnp:class>object.item.audioItem.musicTrack</upnp:class>")
            meta?.artist?.takeIf { it.isNotBlank() }?.let {
                append("<dc:creator>").append(UpnpXml.escape(it)).append("</dc:creator>")
                append("<upnp:artist>").append(UpnpXml.escape(it)).append("</upnp:artist>")
            }
            meta?.album?.takeIf { it.isNotBlank() }?.let { append("<upnp:album>").append(UpnpXml.escape(it)).append("</upnp:album>") }
            meta?.coverUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let {
                append("<upnp:albumArtURI>").append(UpnpXml.escape(it)).append("</upnp:albumArtURI>")
            }
            append("<res protocolInfo=\"http-get:*:").append(UpnpXml.escape(mime)).append(":*\">")
            append(UpnpXml.escape(uri)).append("</res></item></DIDL-Lite>")
        }
    }

    /** `H:MM:SS` untuk `REL_TIME`; detik negatif/NaN menjadi 0:00:00, pecahan dibuang. */
    fun formatTime(seconds: Double): String {
        val total = if (seconds.isNaN() || seconds < 0.0) 0L else seconds.toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }

    /** Urai `H:MM:SS` atau `H:MM:SS.fff`; null untuk `NOT_IMPLEMENTED`, kosong, negatif, atau rusak. */
    fun parseTime(text: String?): Double? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty() || t.startsWith("-")) return null
        val parts = t.split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = parts[2].toDoubleOrNull() ?: return null
        if (h < 0 || m !in 0..59 || s < 0.0 || s >= 61.0) return null
        return h * 3600.0 + m * 60.0 + s
    }

    fun parsePositionInfo(xml: String): UpnpPosition? {
        val pos = parseTime(UpnpXml.text(xml, "RelTime"))
        val dur = parseTime(UpnpXml.text(xml, "TrackDuration"))?.takeIf { it > 0.0 }
        return if (pos == null && dur == null) null else UpnpPosition(pos, dur)
    }

    fun parseTransportState(xml: String): UpnpTransportState =
        when (UpnpXml.text(xml, "CurrentTransportState")?.uppercase()) {
            "PLAYING" -> UpnpTransportState.Playing
            "PAUSED_PLAYBACK", "PAUSED_RECORDING" -> UpnpTransportState.Paused
            "STOPPED" -> UpnpTransportState.Stopped
            "TRANSITIONING" -> UpnpTransportState.Transitioning
            "NO_MEDIA_PRESENT" -> UpnpTransportState.NoMedia
            else -> UpnpTransportState.Unknown
        }

    /** Tipe MIME untuk `protocolInfo`: dari parameter `mime=` (URL YouTube) atau ekstensi; bawaan `audio/mpeg`. */
    fun guessMime(url: String): String {
        val query = url.substringAfter('?', "")
        val fromQuery =
            query
                .split('&')
                .firstOrNull { it.startsWith("mime=") }
                ?.substringAfter('=')
                ?.replace("%2F", "/")
                ?.replace("%2f", "/")
                ?.takeIf { it.startsWith("audio/") && it.length < 40 && it.all { c -> c.isLetterOrDigit() || c in "/.+-" } }
        if (fromQuery != null) return fromQuery
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when (path.substringAfterLast('.', "")) {
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "webm" -> "audio/webm"
            else -> "audio/mpeg"
        }
    }
}
