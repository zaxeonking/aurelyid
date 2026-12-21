package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CloudBackupEnvelopeTest {
    private val file = """{"app":"musicverse","version":1,"schema":2,"exportedAt":1,"items":{"mv:x":"1"}}"""

    @Test
    fun isoUtcTepat() {
        assertEquals("1970-01-01T00:00:00.000Z", isoUtc(0))
        assertEquals("2000-02-29T00:00:00.000Z", isoUtc(951_782_400_000))
        assertEquals("2026-11-25T00:00:00.000Z", isoUtc(1_795_564_800_000))
    }

    @Test
    fun isoUtcDanParseBolakBalik() {
        for (ms in listOf(0L, 951_782_400_000L, 1_795_000_000_123L, 4_102_444_799_999L)) {
            assertEquals(ms, parseIsoUtc(isoUtc(ms)))
        }
        assertNull(parseIsoUtc("kemarin"))
    }

    @Test
    fun bungkusMemenuhiKontrakWorker() {
        val wrapped = (wrapCloudBackup(file, 1_795_564_800_000) as Outcome.Ok).value
        assertTrue(wrapped.contains("\"format\":\"musicverse-backup\""))
        assertTrue(wrapped.contains("\"schemaVersion\":2"))
        assertTrue(wrapped.contains("\"createdAt\":\"2026-11-25T00:00:00.000Z\""))
        assertEquals(1_795_564_800_000, cloudBackupCreatedAtMs(wrapped))
    }

    @Test
    fun bukaBungkusMengembalikanBerkasCadanganYangSama() {
        val wrapped = (wrapCloudBackup(file, 5) as Outcome.Ok).value
        val back = (unwrapCloudBackup(wrapped) as Outcome.Ok).value
        // Harus tetap berkas cadangan sah (dibaca jalur pulihkan yang ada).
        val parsed = parseBackupFile(back)
        assertIs<Outcome.Ok<LegacyExport>>(parsed)
        assertEquals("1", parsed.value.items["mv:x"])
    }

    @Test
    fun formatSalahDitolak() {
        assertIs<Outcome.Err<*>>(unwrapCloudBackup("""{"format":"lain","payload":{}}"""))
        assertIs<Outcome.Err<*>>(unwrapCloudBackup("""{"format":"musicverse-backup"}"""))
        assertIs<Outcome.Err<*>>(unwrapCloudBackup("bukan json"))
        assertIs<Outcome.Err<*>>(wrapCloudBackup("[1]", 0))
    }

    private fun sum(saved: Int, mine: Int, plays: Int) = BackupSummary(keys = 1, savedPlaylists = saved, myPlaylists = mine, recent = 0, plays = plays)

    @Test
    fun peringatanDataTerlaluSedikit() {
        val cloud = sum(10, 5, 100) // 115
        assertTrue(isMuchSmallerThanCloud(sum(0, 0, 0), cloud))
        assertTrue(isMuchSmallerThanCloud(sum(1, 1, 50), cloud)) // 52*2 < 115
        assertEquals(false, isMuchSmallerThanCloud(sum(10, 5, 60), cloud)) // 75*2 >= 115
        assertEquals(false, isMuchSmallerThanCloud(sum(20, 5, 200), cloud)) // lebih banyak
        assertEquals(false, isMuchSmallerThanCloud(sum(0, 0, 0), sum(0, 0, 0))) // cloud kosong
    }
}
