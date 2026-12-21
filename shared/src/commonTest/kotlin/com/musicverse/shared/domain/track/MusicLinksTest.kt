package com.musicverse.shared.domain.track

import com.musicverse.shared.search.ImportInput
import com.musicverse.shared.search.classifyImportInput
import com.musicverse.shared.search.liveLoadTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MusicLinksTest {
    @Test
    fun applePlaylistWithStorefrontAndSlug() {
        val l = parseAppleMusicLink("https://music.apple.com/id/playlist/top-100-indonesia/pl.abc123-XYZ?l=en")
        assertEquals(ImportLink.Apple("id", AppleKind.Playlist, "pl.abc123-XYZ", "https://music.apple.com/id/playlist/pl.abc123-XYZ"), l)
        assertEquals("apple:playlist:pl.abc123-XYZ", l?.key)
    }

    @Test
    fun appleAlbumArtistSongAndSingleTrackOfAlbum() {
        assertEquals(AppleKind.Album, parseAppleMusicLink("music.apple.com/us/album/some-album/1440857781")?.kind)
        assertEquals(AppleKind.Artist, parseAppleMusicLink("https://music.apple.com/us/artist/someone/909253")?.kind)
        assertEquals(AppleKind.Song, parseAppleMusicLink("https://music.apple.com/us/song/x/1440857800")?.kind)
        val single = parseAppleMusicLink("https://music.apple.com/us/album/x/1440857781?i=1440857800")
        assertEquals(AppleKind.Song, single?.kind)
        assertEquals("1440857800", single?.id)
    }

    @Test
    fun appleWithoutStorefrontAndRejects() {
        assertNull(parseAppleMusicLink("https://music.apple.com/playlist/x/pl.abc")?.storefront)
        assertNotNull(parseAppleMusicLink("https://music.apple.com/playlist/x/pl.abc"))
        // Playlist pribadi, halaman lain, host lain.
        assertNull(parseAppleMusicLink("https://music.apple.com/library/playlist/p.abc"))
        assertNull(parseAppleMusicLink("https://music.apple.com/us/browse"))
        assertNull(parseAppleMusicLink("https://example.com/us/album/x/123"))
        assertNull(parseAppleMusicLink("ftp://music.apple.com/us/album/x/123"))
    }

    @Test
    fun youtubePlaylistAlbumArtist() {
        assertEquals(
            ImportLink.Youtube(YoutubeKind.Playlist, "PLabcdefghij", "https://music.youtube.com/playlist?list=PLabcdefghij"),
            parseYoutubeMusicLink("https://music.youtube.com/playlist?list=PLabcdefghij&si=zzz"),
        )
        assertEquals(YoutubeKind.Playlist, parseYoutubeMusicLink("https://music.youtube.com/browse/VLPLabcdefghij")?.kind)
        assertEquals(YoutubeKind.Album, parseYoutubeMusicLink("https://music.youtube.com/browse/MPREb_abcdefg")?.kind)
        assertEquals(YoutubeKind.Artist, parseYoutubeMusicLink("https://music.youtube.com/channel/UCabcdefghijk")?.kind)
        assertEquals("ytm:artist:UCabcdefghijk", parseYoutubeMusicLink("https://music.youtube.com/channel/UCabcdefghijk")?.key)
    }

    @Test
    fun youtubeWatchPicksPlaylistOrSong() {
        assertEquals(YoutubeKind.Playlist, parseYoutubeMusicLink("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabcdefghij")?.kind)
        val song = parseYoutubeMusicLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals(YoutubeKind.Song, song?.kind)
        assertEquals("dQw4w9WgXcQ", song?.id)
        assertEquals("dQw4w9WgXcQ", parseYoutubeMusicLink("https://youtu.be/dQw4w9WgXcQ?si=x")?.id)
        // Campuran otomatis (RD...) tidak bisa diimpor sebagai playlist: jatuh ke lagunya.
        assertEquals(YoutubeKind.Song, parseYoutubeMusicLink("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVMdQw4w9WgXcQ")?.kind)
        assertNull(parseYoutubeMusicLink("https://music.youtube.com/playlist?list=RDAMVMdQw4w9WgXcQ"))
        assertEquals(YoutubeKind.Playlist, parseYoutubeMusicLink("https://music.youtube.com/playlist?list=RDCLAK5uy_abcdefghi")?.kind)
    }

    @Test
    fun youtubeRejectsAccountOnlyAndUnknown() {
        assertNull(parseYoutubeMusicLink("https://music.youtube.com/playlist?list=LM"))
        assertNull(parseYoutubeMusicLink("https://www.youtube.com/playlist?list=WL"))
        assertNull(parseYoutubeMusicLink("https://music.youtube.com/"))
        assertNull(parseYoutubeMusicLink("https://music.youtube.com/browse/FEmusic_home"))
        assertNull(parseYoutubeMusicLink("https://example.com/playlist?list=PLabcdefghij"))
    }

    @Test
    fun serviceAndDispatch() {
        assertEquals(MusicLinkService.Apple, musicLinkService("https://music.apple.com/us/browse"))
        assertEquals(MusicLinkService.Youtube, musicLinkService("youtu.be/abc"))
        assertNull(musicLinkService("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(parseMusicLink("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(parseMusicLink("two words https://music.apple.com/us/album/x/1"))
    }

    @Test
    fun inputClassificationTreatsNewLinksAsPlaylistAndLoadsLive() {
        assertEquals(ImportInput.Playlist, classifyImportInput("https://music.apple.com/us/album/x/1440857781"))
        assertEquals(ImportInput.Playlist, classifyImportInput("music.youtube.com/playlist?list=PLabcdefghij"))
        assertEquals(ImportInput.Playlist, classifyImportInput("youtu.be/dQw4w9WgXcQ"))
        assertEquals("https://music.apple.com/us/album/x/1440857781", liveLoadTarget("https://music.apple.com/us/album/x/1440857781"))
        // Setengah jadi tidak dimuat otomatis.
        assertNull(liveLoadTarget("https://music.apple.com/us/"))
        assertEquals(ImportInput.Search("apple music hits"), classifyImportInput("apple music hits"))
    }
}
