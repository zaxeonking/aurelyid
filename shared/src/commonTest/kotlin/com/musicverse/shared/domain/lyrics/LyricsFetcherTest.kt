package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tes orkestrasi 17.4 dengan port palsu dan waktu virtual (`runTest`). Harapan diturunkan dari `lyricsApi.ts` /
 * `wordLyrics.ts` baris demi baris; skenario kunci dijalankan juga di kode legacy (`17-4-scenarios.mjs`).
 * Kotlin belum dikompilasi/dijalankan.
 */
class LyricsFetcherTest {
    private val track = Track(TrackId("t1"), "Hello", "Adele", "25", 200, null, null, null)

    private fun lrc(n: Int): String =
        (0 until n).joinToString("\n") { i -> "[00:${(i * 5).toString().padStart(2, '0')}.00]Baris ${i + 1}" }

    private fun cand(
        origin: LyricOrigin,
        synced: String? = null,
        plain: String? = null,
        duration: Double? = 200.0,
        instrumental: Boolean = false,
    ) = LyricCandidate("Hello", "Adele", duration, instrumental, plain, synced, origin)

    private fun ok(list: List<LyricCandidate>): AppResult<List<LyricCandidate>> = Outcome.Ok(list)

    private fun ttml(words: Boolean): String =
        buildString {
            append("<tt><body><div>")
            for (i in 0 until 4) {
                val b = i * 5.0
                if (words) {
                    append("<p begin=\"${b}s\" end=\"${b + 4}s\"><span begin=\"${b}s\" end=\"${b + 2}s\">La</span>")
                    append("<span begin=\"${b + 2}s\" end=\"${b + 4}s\">la$i</span></p>")
                } else {
                    append("<p begin=\"${b}s\" end=\"${b + 4}s\">Baris $i</p>")
                }
            }
            append("</div></body></tt>")
        }

    private fun wordLines(words: Boolean): List<LyricLine> =
        (0 until 4).map { i ->
            val t = i * 5.0
            LyricLine(
                time = t,
                text = "Baris $i",
                end = t + 4,
                words = if (words) listOf(LyricWord(t, t + 4, "Baris $i")) else emptyList(),
            )
        }

    private val betterFirst = listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus)

    private class FakeRecords(
        val onLrclib: suspend () -> AppResult<List<LyricCandidate>> = { Outcome.Ok(emptyList()) },
        val onNetease: suspend () -> AppResult<List<LyricCandidate>> = { Outcome.Ok(emptyList()) },
        val onOvh: suspend () -> AppResult<List<LyricCandidate>> = { Outcome.Ok(emptyList()) },
    ) : LyricRecordSource {
        val calls = mutableListOf<String>()

        override suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>> {
            calls += "lrclib"
            return onLrclib()
        }

        override suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>> {
            calls += "netease"
            return onNetease()
        }

        override suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>> {
            calls += "ovh"
            return onOvh()
        }
    }

    private class FakeYt(
        var hit: YtMusicLyricsHit? = null,
        var hits: List<YtVideoHit>? = null,
    ) : YtMusicLyricsSource {
        var calls = 0
        var query: String? = null
        var picked: YtVideoHit? = null

        override suspend fun find(
            track: Track,
            searchQuery: String,
            pick: (List<YtVideoHit>) -> YtVideoHit?,
        ): YtMusicLyricsHit? {
            calls += 1
            query = searchQuery
            hits?.let { picked = pick(it) }
            return hit
        }
    }

    private class FakeWord(
        var binimum: suspend () -> AppResult<String?> = { Outcome.Ok(null) },
        var lyricsPlus: suspend () -> AppResult<List<LyricLine>?> = { Outcome.Ok(null) },
        var better: suspend () -> AppResult<String?> = { Outcome.Ok(null) },
    ) : WordLyricRemote {
        val calls = mutableListOf<String>()
        var lastQuery: WordQuery? = null

        override suspend fun binimumTtml(query: WordQuery): AppResult<String?> {
            calls += "binimum"
            lastQuery = query
            return binimum()
        }

        override suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?> {
            calls += "lyricsplus"
            return lyricsPlus()
        }

        override suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?> {
            calls += "better"
            return better()
        }
    }

    private class FakeIsrc(
        val value: String? = null,
    ) : IsrcResolver {
        var calls = 0

        override suspend fun resolve(track: Track): String? {
            calls += 1
            return value
        }
    }

    private class FakeSettings(
        var prefs: LyricProviderPrefs = LyricProviderPrefs(priority = LyricPriority.YtMusic),
        var pin: LyricSourceId? = null,
    ) : LyricSettings {
        override suspend fun providerPrefs(): LyricProviderPrefs = prefs

        override suspend fun sourcePin(track: Track): LyricSourceId? = pin
    }

    private class Rig(
        val records: FakeRecords = FakeRecords(),
        val yt: FakeYt = FakeYt(),
        val word: FakeWord = FakeWord(),
        val isrc: FakeIsrc = FakeIsrc(),
        val settings: FakeSettings = FakeSettings(),
    ) {
        val fetcher = LyricsFetcher(records, yt, word, isrc, settings)
    }

    private fun AppResult<LyricsResult>.value(): LyricsResult = (this as Outcome.Ok).value

    @Test
    fun lookupDerivesTitleArtistAlbumAndDuration() {
        val t = Track(TrackId("x"), "Adele - Hello (Live)", "Adele, Bob", "", 200, null, null, null)
        val lookup = lyricsLookupFor(t)
        assertEquals("Hello (Live)", lookup.baseTitle)
        assertEquals("Hello", lookup.title)
        assertEquals("Adele, Bob", lookup.artists)
        assertEquals("Adele", lookup.primaryArtist)
        assertNull(lookup.album)
        assertEquals(200.0, lookup.durationSeconds)
        assertNull(lyricsLookupFor(Track(TrackId("y"), "T", "A", "Alb", null, null, null, null)).durationSeconds)
    }

    @Test
    fun youtubeMusicFirstSkipsOtherSources() =
        runTest {
            val rig = Rig(yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, lrc(12), null)))
            val result = rig.fetcher.fetchLyrics(track).value()
            val synced = assertIs<LyricsResult.Synced>(result)
            assertEquals(LyricOrigin.YtMusic, synced.source)
            assertEquals(12, synced.lines.size)
            assertEquals(emptyList(), rig.records.calls)
            assertEquals("Hello Adele", rig.yt.query)
        }

    @Test
    fun youtubePickRejectsWrongSongAndLongDurationGap() =
        runTest {
            val hits =
                listOf(
                    YtVideoHit("1", "Other", "Nobody", 200.0),
                    YtVideoHit("2", "Hello", "Adele", 260.0),
                    YtVideoHit("3", "Hello (Live)", "Adele", 203.0),
                )
            val rig = Rig(yt = FakeYt(null, hits))
            rig.fetcher.fetchLyrics(track)
            assertEquals("3", rig.yt.picked?.id)
        }

    @Test
    fun youtubeMissFallsToRecordSources() =
        runTest {
            val rig = Rig(records = FakeRecords(onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, synced = lrc(20)))) }))
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.Lrclib, synced.source)
            assertEquals(1, rig.yt.calls)
        }

    @Test
    fun youtubeRecordWithUnreadableLrcAndNoPlainStopsTheChainAsNone() =
        runTest {
            val rig = Rig(yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, "tanpa stempel", null)))
            assertEquals(LyricsResult.None, rig.fetcher.fetchLyrics(track).value())
            assertEquals(emptyList(), rig.records.calls)
        }

    @Test
    fun lrclibPriorityTriesRecordSourcesBeforeYoutube() =
        runTest {
            val rig =
                Rig(
                    records = FakeRecords(onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, synced = lrc(20)))) }),
                    yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, lrc(12), null)),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.Lrclib)),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.Lrclib, synced.source)
            assertEquals(0, rig.yt.calls)
        }

    @Test
    fun lrclibPriorityFallsBackToYoutubeWhenNothingFound() =
        runTest {
            val rig =
                Rig(
                    yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, lrc(12), null)),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.Lrclib)),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.YtMusic, synced.source)
        }

    @Test
    fun lrclibPriorityReportsRecordErrorWhenYoutubeAlsoHasNothing() =
        runTest {
            val err = Outcome.Err(MvError.Network(timedOut = false))
            val rig =
                Rig(
                    records = FakeRecords({ err }, { err }, { err }),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.Lrclib)),
                )
            assertEquals(err, rig.fetcher.fetchLyrics(track))
        }

    @Test
    fun errorOnlyWhenEverySourceFailsFirstArrivedWins() =
        runTest {
            val rig =
                Rig(
                    records =
                        FakeRecords(
                            onLrclib = {
                                delay(10)
                                Outcome.Err(MvError.Network(timedOut = true))
                            },
                            onNetease = { Outcome.Err(MvError.BadResponse("a")) },
                            onOvh = { Outcome.Err(MvError.BadResponse("b")) },
                        ),
                )
            assertEquals(Outcome.Err(MvError.BadResponse("a")), rig.fetcher.fetchLyrics(track))
        }

    @Test
    fun noErrorWhenAtLeastOneSourceAnsweredEmpty() =
        runTest {
            val rig = Rig(records = FakeRecords(onNetease = { Outcome.Err(MvError.BadResponse("a")) }))
            assertEquals(LyricsResult.None, rig.fetcher.fetchLyrics(track).value())
        }

    @Test
    fun candidateBeatsErrorsFromOtherSources() =
        runTest {
            val rig =
                Rig(
                    records =
                        FakeRecords(
                            onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, plain = "a\nb  \nc"))) },
                            onNetease = { Outcome.Err(MvError.BadResponse("a")) },
                            onOvh = { Outcome.Err(MvError.BadResponse("b")) },
                        ),
                )
            val plain = assertIs<LyricsResult.Plain>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(listOf("a", "b", "c"), plain.lines)
        }

    @Test
    fun slowSourceIsCancelledAfterGraceWindow() =
        runTest {
            val rig =
                Rig(
                    records =
                        FakeRecords(
                            onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, synced = lrc(20), duration = 203.0))) },
                            onNetease = {
                                delay(2_000)
                                ok(listOf(cand(LyricOrigin.Netease, synced = lrc(20), duration = 200.0)))
                            },
                        ),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.Lrclib, synced.source)
            assertTrue(synced.alternatives.isEmpty())
            assertEquals(SOURCE_GRACE_MS, testScheduler.currentTime)
        }

    @Test
    fun sourceArrivingInsideGraceWindowIsCompared() =
        runTest {
            val rig =
                Rig(
                    records =
                        FakeRecords(
                            onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, synced = lrc(20), duration = 203.0))) },
                            onNetease = {
                                delay(1_000)
                                ok(listOf(cand(LyricOrigin.Netease, synced = lrc(20), duration = 200.0)))
                            },
                        ),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.Lrclib, synced.source)
            assertEquals(1, synced.alternatives.size)
            assertEquals(1_000L, testScheduler.currentTime)
        }

    @Test
    fun plainOnlyResultsDoNotStartGraceWindow() =
        runTest {
            val rig =
                Rig(
                    records =
                        FakeRecords(
                            onOvh = { ok(listOf(cand(LyricOrigin.Ovh, plain = "a\nb\nc", duration = null))) },
                            onNetease = {
                                delay(5_000)
                                ok(listOf(cand(LyricOrigin.Netease, synced = lrc(20), duration = 200.0)))
                            },
                        ),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.Netease, synced.source)
            assertEquals(5_000L, testScheduler.currentTime)
        }

    @Test
    fun pinnedSourceUsesOnlyThatSourceAndNeverSwitches() =
        runTest {
            val rig = Rig(settings = FakeSettings(pin = LyricSourceId.Ovh))
            assertEquals(LyricsResult.None, rig.fetcher.fetchLyrics(track).value())
            assertEquals(listOf("ovh"), rig.records.calls)
            assertEquals(0, rig.yt.calls)
            assertEquals(emptyList(), rig.word.calls)
        }

    @Test
    fun autoSelectionIgnoresSavedPin() =
        runTest {
            val rig = Rig(settings = FakeSettings(pin = LyricSourceId.Ovh))
            rig.fetcher.fetchLyrics(track, LyricSourceSelection.Auto)
            assertEquals(1, rig.yt.calls)
        }

    @Test
    fun explicitSelectionOverridesSavedPin() =
        runTest {
            val rig =
                Rig(
                    yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, null, "a\nb\nc")),
                    settings = FakeSettings(pin = LyricSourceId.Ovh),
                )
            val plain =
                assertIs<LyricsResult.Plain>(
                    rig.fetcher.fetchLyrics(track, LyricSourceSelection.Only(LyricSourceId.YtMusic)).value(),
                )
            assertEquals(LyricOrigin.YtMusic, plain.source)
        }

    @Test
    fun pinnedWordSourceIgnoresMasterSwitchAndDisabledProviders() =
        runTest {
            val rig =
                Rig(
                    word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true)) }),
                    settings =
                        FakeSettings(
                            LyricProviderPrefs(wordSync = false, disabled = listOf(WordProviderId.LyricsPlus)),
                            LyricSourceId.Word,
                        ),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.LyricsPlus, synced.source)
            assertTrue(synced.wordSynced)
            assertNull(synced.duration)
        }

    @Test
    fun wordResultWinsOnWordPriorityWhenCompleteEnough() =
        runTest {
            val rig =
                Rig(
                    records = FakeRecords(onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, synced = lrc(5)))) }),
                    word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true)) }),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.Word)),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.LyricsPlus, synced.source)
        }

    @Test
    fun wordResultDoesNotOverrideYoutubeOnDefaultPriority() =
        runTest {
            val rig =
                Rig(
                    yt = FakeYt(YtMusicLyricsHit("Hello", "Adele", 200.0, lrc(4), null)),
                    word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true)) }),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.YtMusic, synced.source)
        }

    @Test
    fun lineOnlyWordResultStillBeatsNothing() =
        runTest {
            val rig = Rig(word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = false)) }))
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.LyricsPlus, synced.source)
            assertEquals(false, synced.wordSynced)
        }

    @Test
    fun wordResultBeatsRecordErrorsToo() =
        runTest {
            val err = Outcome.Err(MvError.Network(timedOut = false))
            val rig =
                Rig(
                    records = FakeRecords({ err }, { err }, { err }),
                    word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true)) }),
                )
            assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
        }

    @Test
    fun implausibleWordLinesAreSkipped() =
        runTest {
            val rig = Rig(word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true).take(2)) }))
            assertEquals(LyricsResult.None, rig.fetcher.fetchLyrics(track).value())
        }

    @Test
    fun firstWordSyncedProviderWinsOverEarlierLineOnly() =
        runTest {
            val rig =
                Rig(
                    word =
                        FakeWord(
                            lyricsPlus = { Outcome.Ok(wordLines(words = false)) },
                            better = { Outcome.Ok(ttml(words = true)) },
                        ),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.BetterLyrics, synced.source)
            assertTrue(synced.wordSynced)
        }

    @Test
    fun providerOrderFromPreferencesIsRespected() =
        runTest {
            val rig =
                Rig(
                    word =
                        FakeWord(
                            lyricsPlus = { Outcome.Ok(wordLines(words = true)) },
                            better = { Outcome.Ok(ttml(words = true)) },
                        ),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.YtMusic, order = betterFirst)),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.BetterLyrics, synced.source)
            assertEquals(listOf("better"), rig.word.calls)
        }

    @Test
    fun binimumTtmlIsTriedBeforeLyricsPlusMirrors() =
        runTest {
            val rig = Rig(word = FakeWord(binimum = { Outcome.Ok(ttml(words = true)) }))
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.LyricsPlus, synced.source)
            assertEquals(listOf("binimum"), rig.word.calls)
        }

    @Test
    fun implausibleBinimumFallsThroughToLyricsPlus() =
        runTest {
            val short = "<tt><body><div><p begin=\"1.0s\" end=\"2.0s\">x</p></div></body></tt>"
            val rig =
                Rig(
                    word =
                        FakeWord(
                            binimum = { Outcome.Ok(short) },
                            lyricsPlus = { Outcome.Ok(wordLines(words = true)) },
                        ),
                )
            assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(listOf("binimum", "lyricsplus"), rig.word.calls)
        }

    @Test
    fun providerErrorsAreSwallowed() =
        runTest {
            val rig =
                Rig(
                    word =
                        FakeWord(
                            binimum = { Outcome.Err(MvError.Network(false)) },
                            lyricsPlus = { Outcome.Err(MvError.BadResponse("x")) },
                            better = { Outcome.Err(MvError.Network(true)) },
                        ),
                )
            assertEquals(LyricsResult.None, rig.fetcher.fetchLyrics(track).value())
        }

    @Test
    fun totalWordBudgetKeepsEarlierLineOnlyResult() =
        runTest {
            val rig =
                Rig(
                    word =
                        FakeWord(
                            better = { Outcome.Ok(ttml(words = false)) },
                            lyricsPlus = {
                                delay(60_000)
                                Outcome.Ok(wordLines(words = true))
                            },
                        ),
                    settings = FakeSettings(LyricProviderPrefs(priority = LyricPriority.YtMusic, order = betterFirst)),
                )
            val synced = assertIs<LyricsResult.Synced>(rig.fetcher.fetchLyrics(track).value())
            assertEquals(LyricOrigin.BetterLyrics, synced.source)
            assertEquals(false, synced.wordSynced)
            assertEquals(WORD_LYRICS_TOTAL_BUDGET_MS, testScheduler.currentTime)
        }

    @Test
    fun noActiveProvidersMeansNoWordCallsAndNoIsrcLookup() =
        runTest {
            val rig = Rig(settings = FakeSettings(LyricProviderPrefs(wordSync = false)))
            rig.fetcher.fetchLyrics(track)
            assertEquals(emptyList(), rig.word.calls)
            assertEquals(0, rig.isrc.calls)
        }

    @Test
    fun isrcAndQueryFieldsReachTheWordProviders() =
        runTest {
            val rig = Rig(isrc = FakeIsrc("GBBKS1500214"))
            rig.fetcher.fetchLyrics(track)
            val q = rig.word.lastQuery
            assertEquals("GBBKS1500214", q?.isrc)
            assertEquals("Hello", q?.title)
            assertEquals("Adele", q?.artist)
            assertEquals("25", q?.album)
            assertEquals(200.0, q?.durationSeconds)
        }

    @Test
    fun instrumentalRecordIsReported() =
        runTest {
            val instrumental = ok(listOf(cand(LyricOrigin.Lrclib, instrumental = true)))
            val rig = Rig(records = FakeRecords(onLrclib = { instrumental }))
            assertEquals(LyricsResult.Instrumental, rig.fetcher.fetchLyrics(track).value())
        }

    @Test
    fun instrumentalIsNotOverriddenByWordResult() =
        runTest {
            val rig =
                Rig(
                    records = FakeRecords(onLrclib = { ok(listOf(cand(LyricOrigin.Lrclib, instrumental = true))) }),
                    word = FakeWord(lyricsPlus = { Outcome.Ok(wordLines(words = true)) }),
                )
            assertEquals(LyricsResult.Instrumental, rig.fetcher.fetchLyrics(track).value())
        }
}
