package com.musicverse.shared.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ekspektasi dari `appUpdate.ts` legacy, dibaca dari kode **[K]**; belum dijalankan. */
class AppUpdateTest {
    @Test
    fun comparesNumericPartsWithMissingAsZero() {
        assertTrue(compareVersions("0.5.55", "0.5.54.7")!! > 0)
        assertTrue(compareVersions("0.5.54.7", "0.5.54")!! > 0)
        assertEquals(0, compareVersions("0.5.54.0", "0.5.54"))
        assertTrue(compareVersions("0.5.9", "0.5.10")!! < 0)
        assertTrue(compareVersions("v1.0", "0.99.99.99")!! > 0)
    }

    @Test
    fun versionCodeFollowsCiFormula() {
        assertEquals(505407L, versionCodeFor("0.5.54.7"))
        assertEquals(6010000L, versionCodeFor("6.1.0"))
        assertEquals(6010100L, versionCodeFor("v6.1.1"))
        assertNull(versionCodeFor("nightly"))
    }

    @Test
    fun rollbackBuildBlocksNewerNamedReleaseWithLowerCode() {
        // Terpasang: nama 6.0.2 tapi kode dinaikkan ke 6010001 (rollback). Rilis 6.1.0 (kode 6010000) tidak bisa menimpanya.
        assertTrue(!canInstallOver(6_010_001L, "6.1.0"))
        assertTrue(canInstallOver(6_010_001L, "6.1.1"))
        assertTrue(canInstallOver(null, "6.1.0"))
        assertTrue(canInstallOver(6_010_001L, "bukan-versi"))
    }

    @Test
    fun nonNumericIsNull() {
        assertNull(compareVersions("abc", "1.0"))
        assertNull(compareVersions("1.0", ""))
    }

    @Test
    fun parsesReleaseAndPicksFirstApkAsset() {
        val json =
            """{"tag_name":"v0.6.0","body":"  Baru: EQ\nPerbaikan  ","html_url":"https://github.com/x/y/releases/tag/v0.6.0",
            |"assets":[{"name":"notes.txt","browser_download_url":"https://a/notes.txt"},
            |{"name":"MusicVerse.APK","browser_download_url":"https://a/mv.apk"},
            |{"name":"other.apk","browser_download_url":"https://a/other.apk"}]}
            """.trimMargin()
        val r = assertNotNull(parseLatestRelease(json))
        assertEquals("0.6.0", r.version)
        assertEquals("Baru: EQ\nPerbaikan", r.notes)
        assertEquals("https://github.com/x/y/releases/tag/v0.6.0", r.pageUrl)
        assertEquals("https://a/mv.apk", r.apkUrl)
    }

    @Test
    fun apkMustBeHttpsAndFallbacksApply() {
        val r = assertNotNull(parseLatestRelease("""{"tag_name":"0.6.0","assets":[{"name":"a.apk","browser_download_url":"http://a/a.apk"}]}""", "u/r"))
        assertNull(r.apkUrl)
        assertEquals("", r.notes)
        assertEquals("https://github.com/u/r/releases/latest", r.pageUrl)
        assertNull(assertNotNull(parseLatestRelease("""{"tag_name":"1.0"}""")).apkUrl)
    }

    @Test
    fun badJsonOrTagIsNull() {
        for (raw in listOf("", "oops", "[]", "{}", """{"tag_name":5}""", """{"tag_name":"nightly"}""")) assertNull(parseLatestRelease(raw))
    }

    @Test
    fun progressIsNullWithoutTotalAndCapped() {
        assertNull(updateProgress(10, 0))
        assertEquals(0.5f, updateProgress(50, 100))
        assertEquals(1f, updateProgress(150, 100))
    }
}
