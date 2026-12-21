package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tes mode "cari di semua sumber dulu": penilaian persis/mirip, urutan pilihan, henti dini, dan penyimpanan
 * pengaturan. Kotlin belum dikompilasi/dijalankan (CI yang menjalankan).
 */
class LyricBestPickTest {
    private val track = Track(TrackId("t1"), "Hello", "Adele", "25", 200, null, null, null)
    private val lookup = lyricsLookupFor(track)

    private fun line(i: Int) = LyricLine(time = i * 5.0, text = "Baris $i", end = i * 5.0 + 4, words = emptyList())

    private fun wordLine(i: Int) =
        LyricLine(
            time = i * 5.0,
            text = "Baris $i",
            end = i * 5.0 + 4,
            words = listOf(LyricWord(i * 5.0, i * 5.0 + 4, "Baris $i")),
        )

    private fun synced(
        origin: LyricOrigin,
        word: Boolean,
    ) = LyricsResult.Synced((0 until 4).map { if (word) wordLine(it) else line(it) }, null, emptyList(), origin, word)

    private fun plain(origin: LyricOrigin) = LyricsResult.Plain(listOf("a", "b", "c"), null, origin)

    private fun offer(
        origin: LyricOrigin,
        result: LyricsResult,
        grade: MatchGrade = MatchGrade.Exact,
        gap: Double? = null,
        timeMatch: TimeMatch? = null,
    ) = LyricOffer(origin, result, grade, gap, timeMatch)

    @Test
    fun gradeRecordIsExactOnlyWithSameTitleArtistAndNearDuration() {
        assertEquals(MatchGrade.Exact, gradeRecord("Hello", "Adele", 201.0, lookup))
        assertEquals(MatchGrade.Exact, gradeRecord("Hello (Live)", "Adele", 200.0, lookup))
        assertEquals(MatchGrade.Close, gradeRecord("Hello", "Adele", 206.0, lookup))
        assertEquals(MatchGrade.Close, gradeRecord("Hello", "Adele", null, lookup))
        assertEquals(MatchGrade.Close, gradeRecord("Hello There", "Adele", 200.0, lookup))
        assertEquals(MatchGrade.Close, gradeRecord("Hello", "Someone Else", 200.0, lookup))
        assertEquals(MatchGrade.Close, gradeRecord("Hello", "", 200.0, lookup))
    }

    @Test
    fun durationGapIsNullWhenEitherSideUnknown() {
        assertEquals(4.0, durationGapOf(204.0, lookup))
        assertNull(durationGapOf(null, lookup))
    }

    @Test
    fun wordSyncedWinsAndExactTimingWinsAmongLineSynced() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true))
        val close = offer(LyricOrigin.LyricsPlus, synced(LyricOrigin.LyricsPlus, word = true), MatchGrade.Close)
        val exact = offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, word = false), MatchGrade.Exact)
        assertEquals(LyricOrigin.LyricsPlus, picker.pick(listOf(close, exact))?.origin)
        val offTiming = offer(LyricOrigin.Unison, synced(LyricOrigin.Unison, word = false), MatchGrade.Close)
        assertEquals(LyricOrigin.Lrclib, picker.pick(listOf(offTiming, exact))?.origin)
        // Tidak ada yang waktunya pas: yang bisa mengikuti lagu tetap di atas lirik polos.
        val exactPlain = offer(LyricOrigin.YtMusic, plain(LyricOrigin.YtMusic))
        assertEquals(LyricOrigin.Unison, picker.pick(listOf(exactPlain, offTiming))?.origin)
    }

    @Test
    fun wordSyncedWinsAmongExactWhenWordFirst() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val lineSynced = offer(LyricOrigin.YtMusic, synced(LyricOrigin.YtMusic, word = false))
        val wordSynced = offer(LyricOrigin.Kugou, synced(LyricOrigin.Kugou, word = true))
        assertEquals(LyricOrigin.Kugou, picker.pick(listOf(lineSynced, wordSynced))?.origin)
    }

    private fun shiftedWord(
        origin: LyricOrigin,
        shift: Double,
    ) = LyricsResult.Synced(
        (0 until 6).map { i ->
            LyricLine(i * 5.0 + shift, "Baris $i", i * 5.0 + shift + 4, listOf(LyricWord(i * 5.0 + shift, i * 5.0 + shift + 4, "Baris $i")))
        },
        null,
        emptyList(),
        origin,
        true,
    )

    private fun exactLine6() = offer(LyricOrigin.Lrclib, LyricsResult.Synced((0 until 6).map { line(it) }, null, emptyList(), LyricOrigin.Lrclib, false))

    @Test
    fun wordSyncedWithTimingMatchingAnExactSourceWins() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val word = offer(LyricOrigin.Kugou, shiftedWord(LyricOrigin.Kugou, 0.4), MatchGrade.Exact, timeMatch = TimeMatch.Unknown)
        assertEquals(LyricOrigin.Kugou, picker.pick(listOf(exactLine6(), word))?.origin)
    }

    @Test
    fun wordSyncedWithDifferentTimingLosesToExactLineSynced() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val word = offer(LyricOrigin.Kugou, shiftedWord(LyricOrigin.Kugou, 2.5), MatchGrade.Exact, timeMatch = TimeMatch.Unknown)
        assertEquals(LyricOrigin.Lrclib, picker.pick(listOf(word, exactLine6()))?.origin)
    }

    @Test
    fun wordSyncedWithoutAnyReferenceIsKeptUnlessItsEndContradictsTheDuration() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val ok = offer(LyricOrigin.Kugou, shiftedWord(LyricOrigin.Kugou, 0.0), MatchGrade.Exact, timeMatch = TimeMatch.Unknown)
        assertEquals(LyricOrigin.Kugou, picker.pick(listOf(ok))?.origin)
        assertEquals(TimeMatch.Different, wordTimeCheck(ok.result.let { (it as LyricsResult.Synced).lines }, 200.0))
        assertEquals(TimeMatch.Unknown, wordTimeCheck(ok.result.let { (it as LyricsResult.Synced).lines }, 40.0))
        assertEquals(TimeMatch.Different, wordTimeCheck(ok.result.let { (it as LyricsResult.Synced).lines }, 20.0))
        assertEquals(TimeMatch.Unknown, wordTimeCheck(ok.result.let { (it as LyricsResult.Synced).lines }, null))
    }

    @Test
    fun canStopWaitsForAReferenceBeforeTrustingUnprovenWordTiming() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val word = listOf(offer(LyricOrigin.LyricsPlus, shiftedWord(LyricOrigin.LyricsPlus, 0.0), MatchGrade.Exact, timeMatch = TimeMatch.Unknown))
        assertFalse(picker.canStop(word, setOf(LyricOrigin.Lrclib)))
        assertTrue(picker.canStop(word, setOf(LyricOrigin.YtAutoCaption)))
    }

    @Test
    fun medianStartOffsetNeedsEnoughLinesAndMatchesSameText() {
        val a = (0 until 6).map { line(it) }
        assertEquals(0.0, medianStartOffset(a, a))
        assertEquals(2.5, medianStartOffset(a.map { it.copy(time = it.time + 2.5) }, a))
        assertNull(medianStartOffset(a.take(2), a))
    }

    @Test
    fun userOrderDecidesWhenWordFirstIsOff() {
        val order = listOf(LyricOrigin.YtMusic) + LyricSourceOrder.Default.filter { it != LyricOrigin.YtMusic }
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = false, sourceOrder = order))
        val lineSynced = offer(LyricOrigin.YtMusic, synced(LyricOrigin.YtMusic, word = false))
        val wordSynced = offer(LyricOrigin.Kugou, synced(LyricOrigin.Kugou, word = true))
        assertEquals(LyricOrigin.YtMusic, picker.pick(listOf(wordSynced, lineSynced))?.origin)
    }

    @Test
    fun timedBeatsPlainAndOrderBreaksTies() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = false))
        val timed = offer(LyricOrigin.Ovh, synced(LyricOrigin.Ovh, word = false))
        val plainEarlier = offer(LyricOrigin.YtMusic, plain(LyricOrigin.YtMusic))
        assertEquals(LyricOrigin.Ovh, picker.pick(listOf(plainEarlier, timed))?.origin)
        val a = offer(LyricOrigin.Netease, synced(LyricOrigin.Netease, word = false))
        val b = offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, word = false))
        // Lrclib lebih atas dari Netease di urutan bawaan.
        assertEquals(LyricOrigin.Lrclib, picker.pick(listOf(a, b))?.origin)
    }

    @Test
    fun pickIgnoresResultsWithoutLyrics() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true))
        assertNull(picker.pick(listOf(offer(LyricOrigin.Lrclib, LyricsResult.Instrumental), offer(LyricOrigin.Ovh, LyricsResult.None))))
    }

    @Test
    fun canStopOnlyWhenNoPendingSourceCouldWin() {
        val picker = LyricPicker(LyricProviderPrefs(bestMatch = true, wordFirst = true))
        val lrclib = listOf(offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, word = false)))
        // Provider kata masih ditunggu dan bisa menang (per kata): jangan berhenti.
        assertFalse(picker.canStop(lrclib, setOf(LyricOrigin.LyricsPlus, LyricOrigin.Ovh)))
        // Yang tersisa hanya sumber per baris di bawah Lrclib: berhenti.
        assertTrue(picker.canStop(lrclib, setOf(LyricOrigin.Netease, LyricOrigin.Ovh)))
        val word = listOf(offer(LyricOrigin.LyricsPlus, synced(LyricOrigin.LyricsPlus, word = true)))
        // Per kata persis dari provider teratas: tidak ada yang bisa mengalahkan.
        assertTrue(picker.canStop(word, setOf(LyricOrigin.BetterLyrics, LyricOrigin.Lrclib)))
        assertFalse(picker.canStop(emptyList(), setOf(LyricOrigin.Lrclib)))
    }

    @Test
    fun activeSourcesHonourMasterSwitchAndPerSourceSwitches() {
        val all = LyricProviderPrefs(bestMatch = true)
        assertEquals(LyricSourceOrder.Default, all.activeSources())
        val noWord = all.copy(wordSync = false)
        assertEquals(listOf(LyricOrigin.YtMusic, LyricOrigin.Lrclib, LyricOrigin.Netease, LyricOrigin.Ovh), noWord.activeSources())
        val off = all.copy(disabled = listOf(WordProviderId.Kugou), legacyDisabled = listOf(LyricOrigin.Ovh))
        assertFalse(LyricOrigin.Kugou in off.activeSources())
        assertFalse(LyricOrigin.Ovh in off.activeSources())
    }

    @Test
    fun signatureOfLegacyModeIsUnchangedAndBestModeAddsOrder() {
        val legacy = LyricProviderPrefs(priority = LyricPriority.YtMusic)
        assertEquals("lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+ytmusic", legacy.signature())
        val best = legacy.copy(bestMatch = true)
        assertTrue(best.signature().startsWith("lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+ytmusic+best2:w:"))
        assertTrue(best.signature() != best.copy(wordFirst = false).signature())
    }

    @Test
    fun moveSourceKeepsWordOrderInSync() {
        val base = LyricProviderPrefs(bestMatch = true)
        val moved = LyricPrefsEdit.moveSource(base, 1, -1) // BetterLyrics naik di atas LyricsPlus
        assertEquals(LyricOrigin.BetterLyrics, moved.sourceOrder.first())
        assertEquals(listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), moved.order)
        assertEquals(base, LyricPrefsEdit.moveSource(base, 0, -1))
        assertEquals(base, LyricPrefsEdit.moveSource(base, base.sourceOrder.lastIndex, 1))
    }

    @Test
    fun toggleSourceUsesTheRightList() {
        val base = LyricProviderPrefs(bestMatch = true)
        val kugouOff = LyricPrefsEdit.toggleSource(base, LyricOrigin.Kugou)
        assertEquals(listOf(WordProviderId.Kugou), kugouOff.disabled)
        val ovhOff = LyricPrefsEdit.toggleSource(base, LyricOrigin.Ovh)
        assertEquals(listOf(LyricOrigin.Ovh), ovhOff.legacyDisabled)
        assertEquals(base, LyricPrefsEdit.toggleSource(ovhOff, LyricOrigin.Ovh))
        assertTrue(LyricPrefsEdit.isSourceOff(ovhOff, LyricOrigin.Ovh))
        assertEquals(1, LyricPrefsEdit.sourceRank(base, LyricOrigin.LyricsPlus))
        assertNull(LyricPrefsEdit.sourceRank(ovhOff, LyricOrigin.Ovh))
    }

    @Test
    fun appDefaultTurnsBestMatchOn() {
        assertTrue(LyricPrefsEdit.isAppDefault(LyricPrefsEdit.AppDefault))
        assertFalse(LyricPrefsEdit.isAppDefault(LyricProviderPrefs()))
        assertFalse(LyricPrefsEdit.isAppDefault(LyricPrefsEdit.AppDefault.copy(wordFirst = false)))
    }

    // --- Orkestrasi (fetchBest) dengan port palsu ---

    private class Records(
        val lrclibList: List<LyricCandidate> = emptyList(),
        val neteaseList: List<LyricCandidate> = emptyList(),
        val ovhList: List<LyricCandidate> = emptyList(),
    ) : LyricRecordSource {
        override suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(lrclibList)

        override suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(neteaseList)

        override suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(ovhList)
    }

    private val noYt =
        object : YtMusicLyricsSource {
            override suspend fun find(
                track: Track,
                searchQuery: String,
                pick: (List<YtVideoHit>) -> YtVideoHit?,
            ): YtMusicLyricsHit? = null
        }

    private val noIsrc =
        object : IsrcResolver {
            override suspend fun resolve(track: Track): String? = null
        }

    private class Word(
        val simp: List<LyricLine>? = null,
    ) : WordLyricRemote {
        override suspend fun binimumTtml(query: WordQuery): AppResult<String?> = Outcome.Ok(null)

        override suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

        override suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?> = Outcome.Ok(null)

        override suspend fun simpMusic(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(simp)
    }

    private class Settings(
        val prefs: LyricProviderPrefs,
    ) : LyricSettings {
        override suspend fun providerPrefs(): LyricProviderPrefs = prefs

        override suspend fun sourcePin(track: Track): LyricSourceId? = null
    }

    private fun lrcOf(n: Int) = (0 until n).joinToString("\n") { "[00:${(it * 5).toString().padStart(2, '0')}.00]Baris $it" }

    @Test
    fun fetchBestPrefersExactWordSyncedOverExactLineSynced() =
        runTest {
            val records = Records(lrclibList = listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, lrcOf(6), LyricOrigin.Lrclib)))
            val fetcher =
                LyricsFetcher(
                    records,
                    noYt,
                    Word(simp = (0 until 6).map { wordLine(it) }),
                    noIsrc,
                    Settings(LyricProviderPrefs(bestMatch = true)),
                )
            val result = (fetcher.fetchLyrics(track) as Outcome.Ok).value
            val synced = assertIs<LyricsResult.Synced>(result)
            assertEquals(LyricOrigin.SimpMusic, synced.source)
            assertTrue(synced.wordSynced)
        }

    @Test
    fun fetchBestPicksTheExactRecordOverACloseOneFromAHigherSource() =
        runTest {
            val records =
                Records(
                    lrclibList = listOf(LyricCandidate("Hello", "Adele", 206.0, false, null, lrcOf(6), LyricOrigin.Lrclib)),
                    neteaseList = listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, lrcOf(6), LyricOrigin.Netease)),
                )
            val fetcher = LyricsFetcher(records, noYt, Word(), noIsrc, Settings(LyricProviderPrefs(bestMatch = true)))
            val synced = assertIs<LyricsResult.Synced>((fetcher.fetchLyrics(track) as Outcome.Ok).value)
            assertEquals(LyricOrigin.Netease, synced.source)
        }

    @Test
    fun fetchBestSkipsUnverifiedLineSyncedProviderForExactRecord() =
        runTest {
            val records = Records(lrclibList = listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, lrcOf(6), LyricOrigin.Lrclib)))
            val word = Word(simp = (0 until 6).map { line(it) })
            val fetcher = LyricsFetcher(records, noYt, word, noIsrc, Settings(LyricProviderPrefs(bestMatch = true)))
            val synced = assertIs<LyricsResult.Synced>((fetcher.fetchLyrics(track) as Outcome.Ok).value)
            assertEquals(LyricOrigin.Lrclib, synced.source)
        }

    @Test
    fun fetchBestReturnsNoneWhenNothingAnswers() =
        runTest {
            val fetcher = LyricsFetcher(Records(), noYt, Word(), noIsrc, Settings(LyricProviderPrefs(bestMatch = true)))
            assertEquals(LyricsResult.None, (fetcher.fetchLyrics(track) as Outcome.Ok).value)
        }

    @Test
    fun fetchBestSkipsSourcesTheUserTurnedOff() =
        runTest {
            val records = Records(lrclibList = listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, lrcOf(6), LyricOrigin.Lrclib)))
            val prefs = LyricProviderPrefs(bestMatch = true, legacyDisabled = listOf(LyricOrigin.Lrclib))
            val fetcher = LyricsFetcher(records, noYt, Word(), noIsrc, Settings(prefs))
            assertEquals(LyricsResult.None, (fetcher.fetchLyrics(track) as Outcome.Ok).value)
        }
}
