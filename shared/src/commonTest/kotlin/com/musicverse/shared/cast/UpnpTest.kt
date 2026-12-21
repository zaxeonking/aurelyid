package com.musicverse.shared.cast

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"

private fun description(
    deviceType: String = "urn:schemas-upnp-org:device:MediaRenderer:1",
    control: String = "/upnp/control/AVTransport1",
    name: String = "Ruang Tamu &amp; TV",
    extra: String = "",
) = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">$extra
  <device>
    <deviceType>$deviceType</deviceType>
    <friendlyName>$name</friendlyName>
    <UDN>uuid:abc-123</UDN>
    <serviceList>
      <service>
        <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
        <controlURL>/upnp/control/RenderingControl1</controlURL>
      </service>
      <service>
        <serviceType>$AVT</serviceType>
        <controlURL>$control</controlURL>
      </service>
    </serviceList>
  </device>
</root>"""

class UpnpXmlTest {
    @Test
    fun escapeAndUnescapeRoundTrip() {
        val raw = "A & B <c> \"d\" 'e'"
        assertEquals("A &amp; B &lt;c&gt; &quot;d&quot; &apos;e&apos;", UpnpXml.escape(raw))
        assertEquals(raw, UpnpXml.unescape(UpnpXml.escape(raw)))
    }

    @Test
    fun escapeDropsIllegalControlCharacters() {
        assertEquals("ab", UpnpXml.escape("a\u0001b"))
    }

    @Test
    fun unescapeNumericAndUnknownEntities() {
        assertEquals("A-A&nbsp;&", UpnpXml.unescape("&#65;-&#x41;&nbsp;&amp;"))
        assertEquals("a & b", UpnpXml.unescape("a & b"))
    }

    @Test
    fun blocksIgnoreNamespacePrefix() {
        val xml = "<u:Foo xmlns:u=\"x\"><RelTime> 0:00:05 </RelTime></u:Foo>"
        assertEquals("0:00:05", UpnpXml.text(xml, "RelTime"))
        assertEquals(listOf("1", "2"), UpnpXml.blocks("<a>1</a><s:a>2</s:a>", "a"))
        assertNull(UpnpXml.text("<a></a>", "a"))
    }

    @Test
    fun serviceTagDoesNotMatchServiceList() {
        assertTrue(UpnpXml.blocks("<serviceList><x/></serviceList>", "service").isEmpty())
    }
}

class SsdpTest {
    @Test
    fun mSearchHasRequiredHeaders() {
        val m = Ssdp.mSearch("ssdp:all")
        assertTrue(m.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue("MAN: \"ssdp:discover\"\r\n" in m)
        assertTrue("ST: ssdp:all\r\n" in m)
        assertTrue(m.endsWith("\r\n\r\n"))
    }

    @Test
    fun parsesResponseCaseInsensitively() {
        val text =
            "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nlocation: http://192.168.1.5:49152/d.xml\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\nUSN: uuid:abc::x\r\n\r\n"
        val r = assertNotNull(Ssdp.parseResponse(text))
        assertEquals("http://192.168.1.5:49152/d.xml", r.location)
        assertEquals("uuid:abc::x", r.usn)
    }

    @Test
    fun rejectsNonOkAndMissingOrHttpsLocation() {
        assertNull(Ssdp.parseResponse("HTTP/1.1 404 Not Found\r\nLOCATION: http://192.168.1.5/d.xml\r\n\r\n"))
        assertNull(Ssdp.parseResponse("HTTP/1.1 200 OK\r\nST: x\r\n\r\n"))
        assertNull(Ssdp.parseResponse("HTTP/1.1 200 OK\r\nLOCATION: https://192.168.1.5/d.xml\r\n\r\n"))
        assertNull(Ssdp.parseResponse("NOTIFY * HTTP/1.1\r\nLOCATION: http://192.168.1.5/d.xml\r\n\r\n"))
    }
}

class UpnpUrlsTest {
    @Test
    fun parsesHostPortAndPath() {
        val u = assertNotNull(UpnpUrls.parse("http://192.168.1.5:49152/a/b?x=1#f"))
        assertEquals(UpnpUrl("http", "192.168.1.5", 49152, "/a/b?x=1"), u)
        assertEquals(80, UpnpUrls.parse("http://h")?.port)
        assertEquals("/", UpnpUrls.parse("http://h")?.path)
        assertEquals(443, UpnpUrls.parse("https://h/x")?.port)
    }

    @Test
    fun rejectsOddAuthorities() {
        assertNull(UpnpUrls.parse("ftp://h/x"))
        assertNull(UpnpUrls.parse("http://user@h/x"))
        assertNull(UpnpUrls.parse("http://[::1]/x"))
        assertNull(UpnpUrls.parse("http://h:99999/x"))
        assertNull(UpnpUrls.parse("http:///x"))
    }

    @Test
    fun resolvesRelativeReferences() {
        val base = "http://192.168.1.5:49152/dev/device.xml"
        assertEquals("http://192.168.1.5:49152/ctl", UpnpUrls.resolve(base, "/ctl"))
        assertEquals("http://192.168.1.5:49152/dev/ctl", UpnpUrls.resolve(base, "ctl"))
        assertEquals("http://10.0.0.9/x", UpnpUrls.resolve(base, "http://10.0.0.9/x"))
        assertNull(UpnpUrls.resolve(base, "//evil.example/x"))
        assertNull(UpnpUrls.resolve(base, " "))
    }

    @Test
    fun privateRanges() {
        listOf("10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.0.10", "169.254.1.1").forEach { assertTrue(UpnpUrls.isPrivateIpv4(it), it) }
        listOf("8.8.8.8", "172.32.0.1", "127.0.0.1", "192.169.0.1", "example.com", "1.2.3", "1.2.3.256", "a.b.c.d").forEach {
            assertFalse(UpnpUrls.isPrivateIpv4(it), it)
        }
    }

    @Test
    fun loopbackDetection() {
        assertTrue(UpnpUrls.isLoopback("127.0.0.1"))
        assertTrue(UpnpUrls.isLoopback("localhost"))
        assertFalse(UpnpUrls.isLoopback("192.168.1.2"))
    }
}

class UpnpDescriptionTest {
    private val location = "http://192.168.1.5:49152/dev/device.xml"

    @Test
    fun parsesRenderer() {
        val d = assertNotNull(UpnpDescription.parse(description(), location))
        assertEquals("uuid:abc-123", d.id)
        assertEquals("Ruang Tamu & TV", d.name)
        assertEquals("http://192.168.1.5:49152/upnp/control/AVTransport1", d.avTransportControlUrl)
        assertEquals(AVT, d.avTransportServiceType)
    }

    @Test
    fun rejectsMediaServerAndMissingAvTransport() {
        assertNull(UpnpDescription.parse(description(deviceType = "urn:schemas-upnp-org:device:MediaServer:1"), location))
        assertNull(UpnpDescription.parse(description().replace(AVT, "urn:x:service:Other:1"), location))
    }

    @Test
    fun rejectsPublicOrForeignHosts() {
        assertNull(UpnpDescription.parse(description(), "http://8.8.8.8/d.xml"))
        assertNull(UpnpDescription.parse(description(), "https://192.168.1.5/d.xml"))
        assertNull(UpnpDescription.parse(description(control = "http://8.8.8.8/ctl"), location))
        assertNull(UpnpDescription.parse(description(control = "//evil.example/ctl"), location))
    }

    @Test
    fun urlBaseOnSameHostIsUsedButForeignOneIgnored() {
        val same = description(extra = "<URLBase>http://192.168.1.5:8000/</URLBase>")
        assertEquals("http://192.168.1.5:8000/upnp/control/AVTransport1", UpnpDescription.parse(same, location)?.avTransportControlUrl)
        val foreign = description(extra = "<URLBase>http://10.9.9.9:8000/</URLBase>")
        assertEquals("http://192.168.1.5:49152/upnp/control/AVTransport1", UpnpDescription.parse(foreign, location)?.avTransportControlUrl)
    }

    @Test
    fun nameFallsBackToHostAndIsCapped() {
        val noName = description().replace(Regex("<friendlyName>.*</friendlyName>"), "")
        assertEquals("192.168.1.5", UpnpDescription.parse(noName, location)?.name)
        val long = description(name = "x".repeat(200))
        assertEquals(60, UpnpDescription.parse(long, location)?.name?.length)
    }
}

class UpnpSoapTest {
    @Test
    fun formatsAndParsesTime() {
        assertEquals("0:00:00", UpnpSoap.formatTime(0.0))
        assertEquals("0:01:05", UpnpSoap.formatTime(65.9))
        assertEquals("1:00:00", UpnpSoap.formatTime(3600.0))
        assertEquals("0:00:00", UpnpSoap.formatTime(-4.0))
        assertEquals("0:00:00", UpnpSoap.formatTime(Double.NaN))
        assertEquals(3725.5, UpnpSoap.parseTime("1:02:05.5"))
        assertEquals(65.0, UpnpSoap.parseTime("00:01:05"))
        assertNull(UpnpSoap.parseTime("NOT_IMPLEMENTED"))
        assertNull(UpnpSoap.parseTime("-0:00:05"))
        assertNull(UpnpSoap.parseTime("1:75:00"))
        assertNull(UpnpSoap.parseTime(null))
    }

    @Test
    fun envelopeEscapesArguments() {
        val x = UpnpSoap.envelope(AVT, "SetAVTransportURI", listOf("CurrentURI" to "http://h/a?x=1&y=<2>"))
        assertTrue("<CurrentURI>http://h/a?x=1&amp;y=&lt;2&gt;</CurrentURI>" in x)
        assertTrue("<u:SetAVTransportURI xmlns:u=\"$AVT\">" in x)
        assertEquals("\"$AVT#Play\"", UpnpSoap.soapActionHeader(AVT, "Play"))
    }

    @Test
    fun didlIsEscapedTwiceInsideEnvelope() {
        val meta = UpnpTrackMeta("Rock & Roll", "A <B>", "Alb", "https://c/x.jpg")
        val didl = UpnpSoap.didl("http://h/s.mp3", meta, "audio/mpeg")
        assertTrue("<dc:title>Rock &amp; Roll</dc:title>" in didl)
        assertTrue("<upnp:artist>A &lt;B&gt;</upnp:artist>" in didl)
        assertTrue("<upnp:albumArtURI>https://c/x.jpg</upnp:albumArtURI>" in didl)
        assertTrue("protocolInfo=\"http-get:*:audio/mpeg:*\"" in didl)
        val env = UpnpSoap.setUri(AVT, "http://h/s.mp3", meta, "audio/mpeg")
        assertTrue("Rock &amp;amp; Roll" in env)
        assertTrue("&lt;DIDL-Lite" in env)
    }

    @Test
    fun didlFallsBackToDefaultTitleAndDropsBadCover() {
        val didl = UpnpSoap.didl("http://h/s.mp3", UpnpTrackMeta(" ", null, null, "file:///x"), "audio/mpeg")
        assertTrue("<dc:title>MusicVerse</dc:title>" in didl)
        assertFalse("albumArtURI" in didl)
    }

    @Test
    fun seekUsesRelTime() {
        val x = UpnpSoap.seek(AVT, 125.0)
        assertTrue("<Unit>REL_TIME</Unit><Target>0:02:05</Target>" in x)
    }

    @Test
    fun parsesPositionInfo() {
        val xml =
            "<u:GetPositionInfoResponse><TrackDuration>0:03:00</TrackDuration><RelTime>0:00:42</RelTime>" +
                "</u:GetPositionInfoResponse>"
        assertEquals(UpnpPosition(42.0, 180.0), UpnpSoap.parsePositionInfo(xml))
        assertEquals(
            UpnpPosition(5.0, null),
            UpnpSoap.parsePositionInfo("<RelTime>0:00:05</RelTime><TrackDuration>0:00:00</TrackDuration>"),
        )
        assertNull(UpnpSoap.parsePositionInfo("<RelTime>NOT_IMPLEMENTED</RelTime>"))
    }

    @Test
    fun parsesTransportState() {
        fun st(s: String) = UpnpSoap.parseTransportState("<CurrentTransportState>$s</CurrentTransportState>")
        assertEquals(UpnpTransportState.Playing, st("PLAYING"))
        assertEquals(UpnpTransportState.Paused, st("PAUSED_PLAYBACK"))
        assertEquals(UpnpTransportState.Stopped, st("STOPPED"))
        assertEquals(UpnpTransportState.Transitioning, st("TRANSITIONING"))
        assertEquals(UpnpTransportState.NoMedia, st("NO_MEDIA_PRESENT"))
        assertEquals(UpnpTransportState.Unknown, st("WEIRD"))
        assertEquals(UpnpTransportState.Unknown, UpnpSoap.parseTransportState("<x/>"))
    }

    @Test
    fun guessesMime() {
        assertEquals("audio/webm", UpnpSoap.guessMime("https://r.googlevideo.com/vp?mime=audio%2Fwebm&x=1"))
        assertEquals("audio/mp4", UpnpSoap.guessMime("http://h/a/song.M4A?token=1"))
        assertEquals("audio/flac", UpnpSoap.guessMime("http://h/a.flac"))
        assertEquals("audio/mpeg", UpnpSoap.guessMime("http://h/stream"))
        assertEquals("audio/mpeg", UpnpSoap.guessMime("http://h/s?mime=text%2Fhtml"))
    }
}

class RawHttpTest {
    private fun bytes(s: String) = s.encodeToByteArray()

    @Test
    fun buildsPostWithExactContentLength() {
        val url = UpnpUrl("http", "192.168.1.5", 49152, "/ctl")
        val text = RawHttp.buildPost(url, "\"$AVT#Play\"", "<é/>").decodeToString()
        assertTrue(text.startsWith("POST /ctl HTTP/1.1\r\nHost: 192.168.1.5:49152\r\n"))
        assertTrue("SOAPAction: \"$AVT#Play\"\r\n" in text)
        assertTrue("Content-Length: 5\r\n" in text) // "<é/>" = 5 byte UTF-8
        assertTrue(text.endsWith("\r\n\r\n<é/>"))
    }

    @Test
    fun hostHeaderOmitsDefaultPort() {
        val text = RawHttp.buildGet(UpnpUrl("http", "10.0.0.2", 80, "/d.xml")).decodeToString()
        assertTrue(text.startsWith("GET /d.xml HTTP/1.1\r\nHost: 10.0.0.2\r\n"))
    }

    @Test
    fun parsesContentLengthBody() {
        val r = assertNotNull(RawHttp.parseResponse(bytes("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhelloEXTRA")))
        assertEquals(200, r.status)
        assertEquals("hello", r.body)
    }

    @Test
    fun parsesUntilCloseWithoutLength() {
        val r = assertNotNull(RawHttp.parseResponse(bytes("HTTP/1.0 500 Err\r\n\r\nboom")))
        assertEquals(500, r.status)
        assertEquals("boom", r.body)
    }

    @Test
    fun parsesChunkedBody() {
        val raw = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhello\r\n6;ext=1\r\n world\r\n0\r\n\r\n"
        assertEquals("hello world", RawHttp.parseResponse(bytes(raw))?.body)
    }

    @Test
    fun truncatedResponsesAreRejected() {
        assertNull(RawHttp.parseResponse(bytes("HTTP/1.1 200 OK\r\nContent-Length: 10\r\n\r\nabc")))
        assertNull(RawHttp.parseResponse(bytes("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhel")))
        assertNull(RawHttp.parseResponse(bytes("HTTP/1.1 200 OK\r\nContent-Le")))
        assertNull(RawHttp.parseResponse(bytes("garbage\r\n\r\n")))
    }

    @Test
    fun completenessDetection() {
        assertFalse(RawHttp.isComplete(bytes("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhel")))
        assertTrue(RawHttp.isComplete(bytes("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhello")))
        assertFalse(RawHttp.isComplete(bytes("HTTP/1.1 200 OK\r\n\r\nno length, wait for close")))
        assertTrue(RawHttp.isComplete(bytes("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n")))
        assertFalse(RawHttp.isComplete(bytes("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhello\r\n")))
        assertTrue(RawHttp.isComplete(bytes("HTTP/1.1 204 No Content\r\n\r\n")))
    }

    @Test
    fun emptyInputIsNotComplete() {
        assertFalse(RawHttp.isComplete(ByteArray(0)))
        assertContentEquals(ByteArray(0), ByteArray(0))
    }
}
