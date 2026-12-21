package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Ekspektasi dari `trackKey` legacy (`native/offline.ts`) yang dijalankan di Node [V]. Kuncinya menjadi nama berkas
 * dan kunci indeks unduhan, jadi harus SAMA dengan legacy. Kunci `tt-` untuk aksara non-Latin ada di
 * [DownloadKeyNonLatinTest] (bergantung pada `lowercase()` JVM [I]).
 */
class DownloadKeyTest {
    private fun key(
        title: String,
        artists: String? = null,
        url: String? = null,
    ) = downloadKeyOf(title, artists, url)

    @Test
    fun spotifyTrackLinksGiveSpKeys() {
        val id = "4uLU6hMCjMI75M1A2tKUQC"
        assertEquals("sp-$id", key("X", url = "https://open.spotify.com/track/$id"))
        assertEquals("sp-$id", key("X", url = "https://open.spotify.com/intl-id/track/$id?si=abc"))
        assertEquals("sp-$id", key("X", url = "spotify:track:$id"))
        assertEquals("sp-abc123", key("X", url = "SPOTIFY:TRACK:abc123"))
        assertEquals("sp-abc123", key("X", url = "open.spotify.com/track/abc123"))
        assertEquals("sp-abc123", key("X", url = "https://open.spotify.com/embed/track/abc123"))
    }

    @Test
    fun localUrlsGiveLcKeys() {
        assertEquals("lc-12345", key("X", url = "local:12345"))
        // id tak valid -> cadangan hash, bukan kunci lc-
        assertEquals("tt-377mqa", key("X", "Y", "local:12a"))
        assertEquals("tt-377mqa", key("X", "Y", "local:1234567890123456789"))
    }

    @Test
    fun otherUrlsFallBackToTitleArtistHash() {
        val expected = "tt-708phk"
        assertEquals(expected, key("Judul", "Artis"))
        assertEquals(expected, key("Judul", "Artis", ""))
        assertEquals(expected, key("Judul", "Artis", "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals(expected, key("Judul", "Artis", "https://example.com/track/abc"))
        assertEquals("tt-3t41", key(""))
    }

    @Test
    fun hashIgnoresCaseAndWhitespaceRuns() {
        assertEquals("tt-7h58dv", key("  Hello   WORLD ", " The  Band", ""))
        assertEquals(key("  Hello   WORLD ", " The  Band", ""), key("hello world ", " the band"))
        // "|" tidak dirapikan: "a|b" dan "a | b" adalah kunci berbeda (dicek ke legacy Node).
        assertEquals("tt-1g270z7", key("hello world", "the band"))
        assertEquals("tt-453yhz", key("\uFEFFA\u00A0\u00A0B", "C"))
        assertEquals("tt-11gjbu3", key("A\tB\nC", " D "))
    }

    @Test
    fun latinAccentsAreNotStripped() {
        assertEquals("tt-1czehun", key("Caf\u00E9 D\u00E9j\u00E0 Vu", "Beyonc\u00E9"))
        assertEquals("tt-4uy8fc", key("Stra\u00DFe", "\u00C4rzte"))
    }

    @Test
    fun trackOverloadUsesExternalUrlAndArtistText() {
        val track =
            Track(
                id = TrackId("0-x"),
                title = "Judul",
                artistText = "Artis",
                album = "",
                durationSeconds = null,
                coverUrl = null,
                externalUrl = null,
                isrc = null,
            )
        assertEquals("tt-708phk", downloadKeyOf(track))
        assertEquals("sp-abc", downloadKeyOf(track.copy(externalUrl = "https://open.spotify.com/track/abc")))
        assertEquals("lc-7", downloadKeyOf(track.copy(externalUrl = "local:7")))
    }
}

/**
 * Kunci `tt-` untuk judul non-Latin. Nilainya dari V8; `String.lowercase()` JVM diharapkan sama (termasuk sigma akhir
 * Yunani dan `İ` -> `i̇`) tetapi **belum teruji [I]**. Bila tes ini gagal di JVM, kunci unduhan lama untuk judul
 * semacam itu tidak akan ditemukan: itu temuan penting, jangan "diperbaiki" dengan mengubah nilai ekspektasinya.
 */
class DownloadKeyNonLatinTest {
    @Test
    fun matchesLegacyForNonLatinTitles() {
        assertEquals("tt-z32400", downloadKeyOf("\u591C\u306B\u99C6\u3051\u308B", "YOASOBI", null))
        assertEquals("tt-1s4k75q", downloadKeyOf("\u039F\u0394\u03A5\u03A3\u03A3\u0395\u03A5\u03A3", "\u03A3", null))
        assertEquals("tt-v2cxe2", downloadKeyOf("\u0130STANBUL", "", null))
        assertEquals("tt-f8cj2i", downloadKeyOf("Song \uD83C\uDFB5", "A", null))
    }
}
