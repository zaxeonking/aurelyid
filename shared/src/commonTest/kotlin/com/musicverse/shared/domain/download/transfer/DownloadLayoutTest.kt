package com.musicverse.shared.domain.download.transfer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadLayoutTest {
    @Test
    fun partPathUsesKeyAndMp3Suffix() {
        assertEquals("download/sp-abc_1.part.mp3", DownloadLayout.partPath("sp-abc_1"))
        assertEquals("download/meta/tt-1x.json", DownloadLayout.metaPath("tt-1x"))
    }

    @Test
    fun unsafeNamesGiveNoPath() {
        for (bad in listOf("", "../x", "a/b", "a.b", "a b")) {
            assertNull(DownloadLayout.partPath(bad))
            assertNull(DownloadLayout.metaPath(bad))
        }
        assertNull(DownloadLayout.audioPath("../x.mp3"))
        assertNull(DownloadLayout.coverPath("x.png"))
        assertEquals("download/k.m4a", DownloadLayout.audioPath("k.m4a"))
        assertEquals("download/covers/k.jpg", DownloadLayout.coverPath("k.jpg"))
    }
}
