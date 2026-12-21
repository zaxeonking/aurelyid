package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Angka pemeriksaan berkas dan nama dari cermin Python `16-rules-mirror.py`; sisanya dari `downloads.ts`. */
class DownloadRulesTest {
    private fun spotify(
        id: String,
        title: String = "T$id",
        artist: String = "A",
    ) = Track(
        TrackId("x-$id"), title, artist, "", null, null, "https://open.spotify.com/track/$id", null,
    )

    private val wifi = DownloadSettings(wifiOnly = true)
    private val charge = DownloadSettings(chargingOnly = true)
    private val both = DownloadSettings(wifiOnly = true, chargingOnly = true)

    @Test
    fun heldReasonFollowsOnlyTheSwitchesThatAreOn() {
        assertEquals(HeldReason.Wifi, heldReason(wifi, cellular = true, unplugged = true))
        assertEquals(HeldReason.Charging, heldReason(charge, cellular = true, unplugged = true))
        assertEquals(HeldReason.WifiAndCharging, heldReason(both, cellular = true, unplugged = true))
        assertEquals(HeldReason.Wifi, heldReason(both, cellular = true, unplugged = false))
        assertNull(heldReason(DownloadSettings(), cellular = true, unplugged = true))
        assertNull(heldReason(wifi, cellular = false, unplugged = true))
        assertTrue(isHeldByConditions(charge, cellular = false, unplugged = true))
        assertFalse(isHeldByConditions(charge, cellular = true, unplugged = false))
    }

    @Test
    fun heldTexts() {
        assertEquals("Wi-Fi", HeldReason.Wifi.text)
        assertEquals("charging", HeldReason.Charging.text)
        assertEquals("Wi-Fi and charging", HeldReason.WifiAndCharging.text)
        assertEquals("the phone is charging", resumeHintText(HeldReason.Charging))
        assertEquals("connected to Wi-Fi", resumeHintText(HeldReason.Wifi))
        assertEquals("connected to Wi-Fi and charging", resumeHintText(HeldReason.WifiAndCharging))
    }

    @Test
    fun enqueueDecisions() {
        val t = spotify("abc")
        assertEquals(EnqueueResult.Queued, decideEnqueue(t, emptySet(), emptyMap()))
        assertEquals(EnqueueResult.Already, decideEnqueue(t, setOf("sp-abc"), emptyMap()))
        val local = t.copy(externalUrl = "local:42")
        assertEquals(EnqueueResult.Already, decideEnqueue(local, emptySet(), emptyMap()))
        for (status in listOf(TransferStatus.Queued, TransferStatus.Resolving, TransferStatus.Downloading)) {
            val transfers = mapOf("sp-abc" to Transfer("sp-abc", status))
            assertEquals(EnqueueResult.Busy, decideEnqueue(t, emptySet(), transfers))
        }
        val failed = mapOf("sp-abc" to Transfer("sp-abc", TransferStatus.Error))
        assertEquals(EnqueueResult.Queued, decideEnqueue(t, emptySet(), failed))
    }

    @Test
    fun bulkTexts() {
        assertEquals(
            "Downloads are only available in the Android app",
            bulkDownloadText(BulkEnqueueResult(unsupported = true)),
        )
        assertEquals("All songs are already downloaded", bulkDownloadText(BulkEnqueueResult(already = 2, busy = 1)))
        assertEquals("Songs are already downloading", bulkDownloadText(BulkEnqueueResult(busy = 1)))
        assertEquals(
            "Downloading 3 songs. Track progress in the notification or the Downloads tab",
            bulkDownloadText(BulkEnqueueResult(queued = 3)),
        )
        assertEquals(
            "Downloading 3 songs (3 skipped). Track progress in the notification or the Downloads tab",
            bulkDownloadText(BulkEnqueueResult(queued = 3, already = 2, busy = 1)),
        )
    }

    @Test
    fun restoreSkipsDownloadedDuplicatesAndFailedOnesFirstWins() {
        val a = spotify("a")
        val b = spotify("b")
        val c = spotify("c")
        val saved =
            SavedDownloadQueue(
                queue = listOf(a, b, b, c),
                failed = listOf(FailedDownload(c, "x"), FailedDownload(c, "y")),
            )
        val r = restoreDownloadQueue(saved, downloadedKeys = setOf("sp-a"))
        assertEquals(listOf("sp-c"), r.failed.map { downloadKeyOf(it.track) })
        assertEquals("x", r.failed.single().message)
        assertEquals(listOf("sp-b"), r.jobs.map { it.key })
        assertEquals(1, r.restored)
        assertTrue(r.startPaused)
    }

    @Test
    fun restoreOfNothingDoesNotPause() {
        val r = restoreDownloadQueue(SavedDownloadQueue(emptyList(), emptyList()), emptySet())
        assertFalse(r.startPaused)
        val onlyFailed = SavedDownloadQueue(emptyList(), listOf(FailedDownload(spotify("a"), "m")))
        assertFalse(restoreDownloadQueue(onlyFailed, emptySet()).startPaused)
    }

    @Test
    fun sessionTexts() {
        assertEquals("Downloading song", sessionLine(total = 1, done = 0, failed = 0))
        assertEquals("Song 1 of 12", sessionLine(total = 12, done = 0, failed = 0))
        assertEquals("Song 3 of 12", sessionLine(total = 12, done = 1, failed = 1))
        assertEquals("Song 12 of 12", sessionLine(total = 12, done = 12, failed = 0))
        assertNull(finishSessionText(0, 0))
        assertEquals("1 song downloaded", finishSessionText(1, 0))
        assertEquals("5 songs downloaded", finishSessionText(5, 0))
        assertEquals("4 done, 2 failed. Open Downloads to see details.", finishSessionText(4, 2))
        assertEquals("0 done, 1 failed. Open Downloads to see details.", finishSessionText(0, 1))
    }

    @Test
    fun progressPercentRoundsHalfUpAndNeedsAKnownTotal() {
        assertEquals(33, progressPercent(1, 3))
        assertEquals(3, progressPercent(5, 200))
        assertEquals(100, progressPercent(150, 100))
        assertEquals(0, progressPercent(0, 100))
        assertNull(progressPercent(10, 0))
        assertNull(progressPercent(10, -1))
    }

    @Test
    fun retryDelayGrowsThenCaps() {
        assertEquals(2_000L, networkRetryDelayMs(1))
        assertEquals(6_000L, networkRetryDelayMs(3))
        assertEquals(10_000L, networkRetryDelayMs(5))
        assertEquals(10_000L, networkRetryDelayMs(NET_RETRY_MAX))
    }

    private fun checkFile(
        bytes: Long,
        expected: Int?,
        actual: Double?,
        remote: Double? = null,
        declared: Long = 0,
        free: Boolean = false,
    ) = checkDownloadedFile(bytes, expected, actual, remote, declared, free)

    @Test
    fun tinyFileIsInvalid() {
        assertEquals(
            DownloadProblem("The downloaded file is invalid (too small)."),
            checkFile(50 * 1024L, 180, null),
        )
    }

    @Test
    fun truncatedFileMayRetryTheSameSource() {
        assertEquals(
            DownloadProblem("Download was cut off (1000000 of 2000000 bytes).", retrySame = true),
            checkFile(1_000_000, 180, 180.0, declared = 2_000_000),
        )
        assertNull(checkFile(3_000_000, 180, 180.0, declared = 3_000_100))
    }

    @Test
    fun tooSmallForTheExpectedDuration() {
        assertEquals(
            DownloadProblem("The downloaded file is too small for the song's length, likely a preview clip."),
            checkFile(800_000, 180, null),
        )
        assertEquals(
            DownloadProblem("The downloaded file is too small for the song's length, likely a preview clip."),
            checkFile(1_000_000, 300, 30.0),
        )
    }

    @Test
    fun matchingFileWithReadableDurationPasses() {
        assertNull(checkFile(3_000_000, 180, 180.0))
        assertNull(checkFile(3_000_000, 180, 180.0, remote = 178.0))
    }

    @Test
    fun durationDifferentFromThePlaylistIsRejected() {
        assertEquals(
            DownloadProblem("Audio length (150 s) differs by 30 s from the playlist song (180 s)."),
            checkFile(3_000_000, 180, 150.0),
        )
    }

    @Test
    fun durationDifferentFromTheSourceMayRetryTheSameSource() {
        assertEquals(
            DownloadProblem(
                "File length (180 s) does not match the source (170 s), download is incomplete.",
                retrySame = true,
            ),
            checkFile(3_000_000, 180, 180.0, remote = 170.0),
        )
    }

    @Test
    fun unreadableDurationFallsBackToThePlaylistDuration() {
        assertNull(checkFile(3_000_000, 180, null))
        assertEquals(
            DownloadProblem("Song length is unknown and the file cannot be verified."),
            checkFile(3_000_000, null, null),
        )
    }

    @Test
    fun implausibleBitrateIsRejectedBothWays() {
        assertEquals(
            DownloadProblem(
                "File size is unusual for its length (67 kbps), it may not be the intended song.",
            ),
            checkFile(1_500_000, 180, 180.0),
        )
        assertEquals(
            DownloadProblem(
                "File size is unusual for its length (400 kbps), it may not be the intended song.",
            ),
            checkFile(9_000_000, 180, 180.0),
        )
    }

    @Test
    fun manualPickOnlyGuardsIntegrity() {
        assertNull(checkFile(3_000_000, null, null, free = true))
        assertNull(checkFile(3_000_000, 180, 300.0, free = true))
        // Durasi sumber tidak dibandingkan untuk pilihan manual/podcast (dulu: ditolak setelah 100% lalu diunduh ulang).
        assertNull(checkFile(3_000_000, 180, 300.0, remote = 200.0, free = true))
        // Berkas terpotong menurut ukuran server tetap ditolak.
        assertNotNull(checkFile(3_000_000, 180, 300.0, declared = 9_000_000, free = true))
    }

    @Test
    fun longPodcastToleratesSmallSourceDurationDrift() {
        // 45 menit: durasi sumber meleset 40 dtk (1,5%) = lolos untuk podcast, tetapi tetap ditolak untuk lagu biasa.
        assertNull(checkFile(40_000_000, null, 2_740.0, remote = 2_700.0, free = true))
        // Meleset jauh (probe VBR/metadata salah) juga lolos untuk podcast.
        assertNull(checkFile(40_000_000, null, 2_740.0, remote = 3_900.0, free = true))
        assertEquals(
            DownloadProblem(
                "File length (2740 s) does not match the source (2700 s), download is incomplete.",
                retrySame = true,
            ),
            checkFile(40_000_000, null, 2_740.0, remote = 2_700.0),
        )
    }

    @Test
    fun exportNameCleansForbiddenCharacters() {
        assertEquals("Artis - Judul A B.m4a", exportDisplayName(spotify("a", "Judul: A/B", "Artis"), "m4a"))
        assertEquals("A B - C.mp3", exportDisplayName(spotify("a", "C?", "  A\t\tB "), "mp3"))
    }

    @Test
    fun exportNameFallsBackAndTruncates() {
        assertEquals("MusicVerse.mp3", exportDisplayName(spotify("a", "", ""), "mp3"))
        assertEquals("A.mp3", exportDisplayName(spotify("a", "", "A"), "mp3"))
        val long = exportDisplayName(spotify("a", "y", "x".repeat(200)), "mp3")
        assertEquals(124, long.length)
        assertTrue(long.startsWith("xxxxx"))
    }

    @Test
    fun mimeByExtension() {
        assertEquals("audio/mp4", mimeForExtension("m4a"))
        assertEquals("audio/mpeg", mimeForExtension("mp3"))
        assertEquals("audio/webm", mimeForExtension("webm"))
        assertEquals("audio/mpeg", mimeForExtension("xyz"))
    }

    @Test
    fun lowBitratePodcastIsNotRejectedAsTooSmall() {
        // 60 menit, 32 kbps mono (~4 KB/dtk = 14,4 MB): di bawah batas lagu 5 KB/dtk tetapi wajar untuk podcast.
        assertNull(checkFile(14_400_000, 3_600, 3_600.0, remote = 3_600.0, free = true))
        // Lagu biasa dengan ukuran sekecil itu tetap ditolak.
        assertNotNull(checkFile(14_400_000, 3_600, 3_600.0, remote = 3_600.0, free = false))
    }
}
