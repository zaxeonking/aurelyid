package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.network.AssumeOnline
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.domain.download.BAD_SIGNAL_TEXT
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.JobEvent
import com.musicverse.shared.domain.download.MISMATCH_ROUNDS_MAX
import com.musicverse.shared.domain.download.NET_RETRY_MAX
import com.musicverse.shared.domain.download.transfer.RangeFailure
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class DownloadJobRunnerTest {
    private class Rig(
        val resolver: ScriptedResolver,
        val transfer: ScriptedTransfer,
        val finish: ScriptedFinish,
        val save: SaveSpy,
        val runner: DownloadJobRunner,
    ) {
        val events = ArrayList<JobEvent>()
    }

    private fun TestScope.rig(
        resolver: List<DownloadSourceResult> = listOf(found()),
        transfer: List<com.musicverse.shared.domain.download.transfer.RangeDownloadResult> = listOf(transferDone()),
        finish: List<com.musicverse.shared.domain.download.finish.FinishOutcome> = listOf(finishDone()),
        saveFails: Boolean = false,
        network: NetworkStatus = AssumeOnline,
        progress: Pair<Long, Long>? = null,
    ): Rig {
        val r = ScriptedResolver(resolver)
        val t = ScriptedTransfer(transfer, progress)
        val f = ScriptedFinish(finish)
        val s = SaveSpy(saveFails)
        return Rig(r, t, f, s, DownloadJobRunner(r, t, f::finish, s::save, network, testClock()))
    }

    private suspend fun Rig.run(
        settings: DownloadSettings = DownloadSettings(),
        interrupted: () -> Boolean = { false },
    ): JobResult = runner.run(sampleJob(), settings, interrupted) { events += it }

    @Test
    fun successSavesDownloadWithKeyAsTrackId() =
        runTest {
            val rig = rig(progress = 1_000L to 3_000_000L)
            val result = rig.run()
            val done = assertIs<JobResult.Done>(result)
            assertEquals("k1", done.download.key)
            assertEquals(TrackId("k1"), done.download.track.id)
            assertEquals("k1.m4a", done.download.fileName)
            assertEquals("k1.jpg", done.download.coverFileName)
            assertTrue(done.download.tagged)
            assertEquals(listOf(done.download), rig.save.saved)
            assertEquals(JobEvent.Downloading("k1"), rig.events.first())
            assertTrue(JobEvent.Progress("k1", 1_000L, 3_000_000L) in rig.events)
        }

    @Test
    fun finishRequestCarriesSourceFacts() =
        runTest {
            val rig =
                rig(
                    resolver = listOf(found(remote = 199.5, cover = "https://img.test/src.jpg")),
                    transfer = listOf(transferDone(bytes = 2_900_000L, total = 3_000_000L)),
                )
            rig.runner.run(
                com.musicverse.shared.domain.download.DownloadJob(sampleTrack(cover = null), "k1"),
                DownloadSettings(exportMusic = true),
                { false },
            ) { }
            val request = rig.finish.requests.single()
            assertEquals(200, request.expectedSeconds)
            assertEquals(199.5, request.remoteSeconds)
            assertEquals(3_000_000L, request.declaredBytes)
            assertEquals("https://img.test/src.jpg", request.coverUrl)
            assertTrue(request.exportMusic)
            assertFalse(request.free)
            val meta = request.buildMetaJson!!("k1.m4a", "k1.jpg", 3_000_000L)
            assertTrue("\"key\":\"k1\"" in meta, meta)
        }

    @Test
    fun trackCoverWinsOverSourceCover() =
        runTest {
            val rig = rig(resolver = listOf(found(cover = "https://img.test/src.jpg")))
            rig.run()
            assertEquals("https://img.test/c.jpg", rig.finish.requests.single().coverUrl)
        }

    @Test
    fun noAudioFailsAtOnce() =
        runTest {
            val rig = rig(resolver = listOf(sourceFailure(SourceFailureKind.NoAudio, "Tak ada audio.")))
            assertEquals(JobResult.Failed("Tak ada audio."), rig.run())
            assertEquals(1, rig.resolver.requests.size)
            assertEquals(0, currentTime)
        }

    @Test
    fun transientResolveRetriesThenGivesUpWithBadSignalText() =
        runTest {
            val rig = rig(resolver = listOf(sourceFailure(SourceFailureKind.Transient)))
            assertEquals(JobResult.Failed(BAD_SIGNAL_TEXT), rig.run())
            assertEquals(NET_RETRY_MAX + 1, rig.resolver.requests.size)
        }

    @Test
    fun transientResolveWaitsGrowingDelay() =
        runTest {
            val rig = rig(resolver = listOf(sourceFailure(SourceFailureKind.Transient), found()))
            assertIs<JobResult.Done>(rig.run())
            assertEquals(2_000L, currentTime)
        }

    @Test
    fun clipOnlyRoundsAreBoundedAndClearAvoid() =
        runTest {
            val rig = rig(resolver = listOf(sourceFailure(SourceFailureKind.ClipOnly, "Hanya cuplikan.")))
            assertEquals(JobResult.Failed("Hanya cuplikan."), rig.run())
            assertEquals(MISMATCH_ROUNDS_MAX + 1, rig.resolver.requests.size)
            assertTrue(rig.resolver.requests.all { it.avoid.isEmpty() })
        }

    @Test
    fun unsafeUrlFails() =
        runTest {
            val rig = rig(resolver = listOf(found(url = "ftp://x/a.mp3")))
            assertEquals(JobResult.Failed("Invalid audio source."), rig.run())
            assertTrue(rig.transfer.downloads.isEmpty())
        }

    @Test
    fun interruptedBeforeStartDoesNothing() =
        runTest {
            val rig = rig()
            assertEquals(JobResult.Interrupted, rig.run(interrupted = { true }))
            assertTrue(rig.resolver.requests.isEmpty())
        }

    @Test
    fun interruptedBeforeDownloadSkipsTransfer() =
        runTest {
            val rig = rig()
            var calls = 0
            // Putaran awal lolos; titik aman sebelum berkas diunduh menghentikan.
            val result = rig.run(interrupted = { ++calls > 1 })
            assertEquals(JobResult.Interrupted, result)
            assertEquals(1, rig.resolver.requests.size)
            assertTrue(rig.transfer.downloads.isEmpty())
        }

    @Test
    fun interruptedDuringBackoffStopsPromptly() =
        runTest {
            val rig = rig(resolver = listOf(sourceFailure(SourceFailureKind.Transient)))
            var stop = false
            var result: JobResult? = null
            val job = launch { result = rig.run(interrupted = { stop }) }
            advanceTimeBy(500)
            stop = true
            advanceTimeBy(300)
            job.join()
            assertEquals(JobResult.Interrupted, result)
            assertEquals(1, rig.resolver.requests.size)
        }

    @Test
    fun rejectedTwiceSkipsPluginAndKeepsPart() =
        runTest {
            val rejected = RangeFailure.Http(403, "ditolak")
            val rig =
                rig(
                    transfer =
                        listOf(
                            transferFailed(rejected),
                            transferFailed(rejected),
                            transferDone(),
                        ),
                )
            assertIs<JobResult.Done>(rig.run())
            assertEquals(3, rig.resolver.requests.size)
            assertTrue(rig.resolver.requests[0].avoid.isEmpty())
            assertTrue(rig.resolver.requests[1].avoid.isEmpty())
            assertEquals(setOf(PLUGIN_A), rig.resolver.requests[2].avoid)
            assertTrue(rig.transfer.deleted.isEmpty())
        }

    @Test
    fun otherHttpErrorDeletesPartAndRetries() =
        runTest {
            val rig = rig(transfer = listOf(transferFailed(RangeFailure.Http(400, "buruk")), transferDone()))
            assertIs<JobResult.Done>(rig.run())
            assertEquals(listOf("k1"), rig.transfer.deleted)
        }

    @Test
    fun networkFailureKeepsPartAndRetries() =
        runTest {
            val rig = rig(transfer = listOf(transferFailed(RangeFailure.Network("putus")), transferDone()))
            assertIs<JobResult.Done>(rig.run())
            assertTrue(rig.transfer.deleted.isEmpty())
        }

    @Test
    fun ioFailureFailsImmediatelyWithItsOwnMessage() =
        runTest {
            val rig = rig(transfer = listOf(transferFailed(RangeFailure.Io("Disk penuh."))))
            assertEquals(JobResult.Failed("Disk penuh."), rig.run())
            assertEquals(1, rig.transfer.downloads.size)
        }

    @Test
    fun endlessNetworkFailureEndsWithBadSignal() =
        runTest {
            val rig = rig(transfer = listOf(transferFailed(RangeFailure.Network("putus"))))
            assertEquals(JobResult.Failed(BAD_SIGNAL_TEXT), rig.run())
            assertEquals(NET_RETRY_MAX + 1, rig.transfer.downloads.size)
        }

    @Test
    fun retryWaitsForInternetToReturn() =
        runTest {
            val net = FlakyNetwork(offlinePolls = 3)
            val rig =
                rig(
                    transfer = listOf(transferFailed(RangeFailure.Network("putus")), transferDone()),
                    network = net,
                )
            assertIs<JobResult.Done>(rig.run())
            // 2 dtk jeda naik + 3 dtk menunggu internet (3 pemeriksaan offline, 1 detik tiap kali).
            assertEquals(5_000L, currentTime)
            assertEquals(4, net.polls)
        }

    @Test
    fun notAudioSkipsPluginSourceThenSucceeds() =
        runTest {
            val rig =
                rig(
                    resolver = listOf(found(source = PLUGIN_A), found(source = PLUGIN_B)),
                    finish = listOf(com.musicverse.shared.domain.download.finish.FinishOutcome.NotAudio, finishDone()),
                )
            assertIs<JobResult.Done>(rig.run())
            assertEquals(setOf(PLUGIN_A), rig.resolver.requests[1].avoid)
        }

    @Test
    fun rejectedMismatchSkipsPlugin() =
        runTest {
            val rig =
                rig(
                    resolver = listOf(found(source = PLUGIN_A), found(source = PLUGIN_B)),
                    finish = listOf(rejected(retrySame = false), finishDone()),
                )
            assertIs<JobResult.Done>(rig.run())
            assertEquals(setOf(PLUGIN_A), rig.resolver.requests[1].avoid)
            assertEquals(0, currentTime)
        }

    @Test
    fun rejectedTruncatedRetriesSameSourceAfterBackoff() =
        runTest {
            val rig = rig(finish = listOf(rejected(retrySame = true), finishDone()))
            assertIs<JobResult.Done>(rig.run())
            assertTrue(rig.resolver.requests.all { it.avoid.isEmpty() })
            assertEquals(2_000L, currentTime)
        }

    @Test
    fun mismatchWithoutPluginSourceUsesRoundsThenFails() =
        runTest {
            val rig =
                rig(
                    resolver = listOf(found(source = null)),
                    finish = listOf(rejected(retrySame = false, reason = "Bukan lagunya.")),
                )
            assertEquals(JobResult.Failed("Bukan lagunya."), rig.run())
            assertEquals(MISMATCH_ROUNDS_MAX + 1, rig.finish.requests.size)
        }

    @Test
    fun finishFailureFailsJobAndSavesNothing() =
        runTest {
            val rig =
                rig(
                    finish =
                        listOf(com.musicverse.shared.domain.download.finish.FinishOutcome.Failed("Ganti nama gagal.")),
                )
            assertEquals(JobResult.Failed("Ganti nama gagal."), rig.run())
            assertTrue(rig.save.saved.isEmpty())
        }

    @Test
    fun saveFailureFailsJob() =
        runTest {
            val rig = rig(saveFails = true)
            assertEquals(JobResult.Failed("Download finished but could not be recorded."), rig.run())
        }

    @Test
    fun qualityAndFallbackReachResolver() =
        runTest {
            val rig = rig()
            val settings =
                DownloadSettings(
                    quality = com.musicverse.shared.domain.download.DownloadQuality.Low,
                    thirdPartyFallback = true,
                )
            rig.run(settings)
            val request = rig.resolver.requests.single()
            assertEquals(com.musicverse.shared.domain.download.DownloadQuality.Low, request.quality)
            assertTrue(request.thirdPartyFallback)
        }

    @Test
    fun unavailableResolverFailsWithItsMessage() =
        runTest {
            val rig = rig()
            val runner =
                DownloadJobRunner(
                    UnavailableDownloadResolver,
                    rig.transfer,
                    rig.finish::finish,
                    rig.save::save,
                    AssumeOnline,
                    testClock(),
                )
            val result = runner.run(sampleJob(), DownloadSettings(), { false }) { }
            assertEquals(JobResult.Failed(UnavailableDownloadResolver.MESSAGE), result)
        }
    private fun foundManual(): DownloadSourceResult =
        DownloadSourceResult.Found(ResolvedDownloadSource("https://cdn.test/m.m4a", "UA", PLUGIN_A, 250.0, null, manual = true))

    @Test
    fun manualPickIsFreeFromSongRulesAndDropsStalePart() =
        runTest {
            val rig = rig(resolver = listOf(foundManual()))
            assertIs<JobResult.Done>(rig.run())
            // Hanya integritas berkas yang dijaga (durasi playlist 200 dtk vs pilihan 250 dtk tidak boleh menolak).
            assertTrue(rig.finish.requests.single().free)
            // Sisa .part dari sumber otomatis yang gagal tidak disambung ke sumber pilihan.
            assertEquals(listOf("k1"), rig.transfer.deleted)
        }

    @Test
    fun manualPickRejectedFailsOnceInsteadOfLoopingFrom0() =
        runTest {
            val rig = rig(resolver = listOf(foundManual()), finish = listOf(rejected(retrySame = false, reason = "bukan lagu ini")))
            assertEquals(JobResult.Failed("bukan lagu ini"), rig.run())
            assertEquals(1, rig.transfer.downloads.size)
        }

    @Test
    fun manualPickNotAudioFailsOnce() =
        runTest {
            val rig = rig(resolver = listOf(foundManual()), finish = listOf(com.musicverse.shared.domain.download.finish.FinishOutcome.NotAudio))
            assertIs<JobResult.Failed>(rig.run())
            assertEquals(1, rig.transfer.downloads.size)
        }
}
