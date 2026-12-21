package com.musicverse.shared.domain.download.local

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalAudioScanRulesTest {
    private val pkg = "com.musicverse.app"

    private fun row(
        id: Long = 1,
        title: String = "Judul",
        artist: String = "Artis",
        album: String = "Album",
        displayName: String = "judul.mp3",
        relativePath: String? = "Music/",
        data: String? = null,
        owner: String? = "com.other",
    ) = MediaStoreAudioRow(
        id, title, artist, album, 200_000, 3_000_000, 1_700_000_000, displayName, relativePath, data, owner,
    )

    @Test
    fun ownerSamePackageIgnoringCaseIsOwn() {
        assertTrue(isOwnMediaFile(null, null, "COM.MusicVerse.App", pkg))
        assertFalse(isOwnMediaFile(null, null, "com.other", pkg))
        assertFalse(isOwnMediaFile(null, null, "", pkg))
    }

    @Test
    fun exportFolderAndAppDataFolderAreOwn() {
        assertTrue(isOwnMediaFile("Music/MusicVerse/", null, null, pkg))
        assertTrue(isOwnMediaFile("music\\musicverse\\sub\\", null, null, pkg))
        assertTrue(isOwnMediaFile("Android/data/com.musicverse.app/files/download/", null, null, pkg))
        assertFalse(isOwnMediaFile("Music/Other/", null, null, pkg))
        // awalan harus di awal untuk relative path: "Download/Music/MusicVerse/" bukan folder ekspor
        assertFalse(isOwnMediaFile("Download/Music/MusicVerse/", null, null, pkg))
    }

    @Test
    fun legacyDataPathMatchesAnywhere() {
        assertTrue(isOwnMediaFile(null, "/storage/emulated/0/Music/MusicVerse/a.mp3", null, pkg))
        assertTrue(isOwnMediaFile(null, "/storage/emulated/0/Android/data/com.musicverse.app/files/x.mp3", null, pkg))
        assertFalse(isOwnMediaFile(null, "/storage/emulated/0/Music/Lain/a.mp3", null, pkg))
        // tanpa garis miring di depan awalan ekspor: bukan folder ekspor
        assertFalse(isOwnMediaFile(null, "music/musicverse/a.mp3", null, pkg))
    }

    @Test
    fun titleFallsBackToFileNameWithoutLastExtension() {
        assertEquals("lagu.v2", row(title = "", displayName = "lagu.v2.mp3").toLocalAudioDto().title)
        assertEquals("lagu", row(title = "<unknown>", displayName = "lagu.flac").toLocalAudioDto().title)
        assertEquals(".mp3", row(title = "", displayName = ".mp3").toLocalAudioDto().title)
        assertEquals("tanpa-ekstensi", row(title = "", displayName = "tanpa-ekstensi").toLocalAudioDto().title)
        assertEquals("Judul", row().toLocalAudioDto().title)
    }

    @Test
    fun unknownArtistBecomesEmptyAndSecondsBecomeMillis() {
        val dto = row(artist = "<unknown>").toLocalAudioDto()
        assertEquals("", dto.artist)
        assertEquals(1_700_000_000_000L, dto.addedAt)
        assertEquals("1", dto.id)
    }

    @Test
    fun scanDropsOwnRowsAndKeepsOrder() {
        val rows =
            sequenceOf(
                row(id = 3),
                row(id = 2, relativePath = "Music/MusicVerse/"),
                row(id = 1, owner = pkg),
                row(id = 4),
            )
        assertEquals(listOf("3", "4"), scanMediaStoreRows(rows, pkg).map { it.id })
    }
}
