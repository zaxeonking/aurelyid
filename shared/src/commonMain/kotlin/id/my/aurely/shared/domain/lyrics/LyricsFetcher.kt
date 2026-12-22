package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

const val SOURCE_GRACE_MS = 1_500L

const val WORD_LYRICS_TOTAL_BUDGET_MS = 7_000L

const val BEST_MATCH_BUDGET_MS = 9_000L

const val YT_MUSIC_LYRICS_BUDGET_MS = 7_000L

fun lyricsLookupFor(track: Track): LyricsLookup {
    val baseTitle = stripArtistPrefix(track.title, track.artistText)
    return LyricsLookup(
        baseTitle = baseTitle,
        title = cleanTitle(baseTitle).ifEmpty { baseTitle },
        artists = track.artistText,
        primaryArtist = primaryArtist(track.artistText),
        album = track.album.ifEmpty { null },
        durationSeconds = track.durationSeconds?.toDouble(),
    )
}

fun wordLyricsResult(hit: WordLyricsHit): LyricsResult.Synced =
    LyricsResult.Synced(
        lines = hit.lines,
        duration = null,
        alternatives = emptyList(),
        source = LyricSourceOrder.originOf(hit.provider),
        wordSynced = hit.wordSynced,
        attribution = hit.attribution,
    )

private enum class RecordSourceId { Lrclib, Netease, Ovh }

private fun String?.present(): Boolean = !isNullOrEmpty()

private suspend fun <T> quiet(block: suspend () -> T?): T? =
    try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        null
    }

class LyricsFetcher(
    private val records: LyricRecordSource,
    private val yt: YtMusicLyricsSource,
    private val word: WordLyricRemote,
    private val isrc: IsrcResolver,
    private val settings: LyricSettings = DefaultLyricSettings,
) {
    suspend fun fetchLyrics(
        track: Track,
        selection: LyricSourceSelection = LyricSourceSelection.Saved,
    ): AppResult<LyricsResult> =
        when (val found = fetchRaw(track, selection)) {
            is Outcome.Ok -> Outcome.Ok(repairLyrics(found.value))
            is Outcome.Err -> found
        }

    private suspend fun fetchRaw(
        track: Track,
        selection: LyricSourceSelection,
    ): AppResult<LyricsResult> =
        coroutineScope<AppResult<LyricsResult>> {
            val lookup = lyricsLookupFor(track)
            val pinned =
                when (selection) {
                    LyricSourceSelection.Saved -> settings.sourcePin(track)
                    LyricSourceSelection.Auto -> null
                    is LyricSourceSelection.Only -> selection.id
                }
            if (pinned != null) return@coroutineScope fromSource(track, lookup, pinned)

            val prefs = settings.providerPrefs()
            if (prefs.bestMatch) return@coroutineScope fetchBest(track, lookup, prefs)
            val wordJob = async { quiet { wordLyrics(track, lookup, prefs.activeWordProviders()) } }
            val legacy = legacyChain(track, lookup, prefs.priority)
            val hit = wordJob.await()
            if (hit != null && shouldPreferWord(hit, legacy.getOrNull(), prefs.priority)) {
                Outcome.Ok(wordLyricsResult(hit))
            } else {
                legacy
            }
        }

    private class Arrival(
        val origin: LyricOrigin,
        val offer: LyricOffer? = null,
        val instrumental: Boolean = false,
        val error: MvError? = null,
    )

    private suspend fun fetchBest(
        track: Track,
        lookup: LyricsLookup,
        prefs: LyricProviderPrefs,
    ): AppResult<LyricsResult> =
        coroutineScope<AppResult<LyricsResult>> {
            val active = prefs.activeSources()
            if (active.isEmpty()) return@coroutineScope Outcome.Ok(LyricsResult.None)
            val picker = LyricPicker(prefs, "${lookup.title} ${lookup.artists} ${lookup.album.orEmpty()}")
            val arrivals = Channel<Arrival>(Channel.UNLIMITED)
            val isrcJob =
                if (active.any { LyricSourceOrder.isWordProvider(it) }) async { quiet { isrc.resolve(track) } } else null
            val jobs =
                active.map { origin ->
                    launch {
                        val arrival =
                            try {
                                sourceArrival(origin, track, lookup, isrcJob)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                Arrival(origin)
                            }
                        arrivals.send(arrival)
                    }
                }
            val pending = active.toMutableSet()
            val offers = mutableListOf<LyricOffer>()
            val errors = mutableListOf<MvError>()
            var instrumental = false
            withTimeoutOrNull(BEST_MATCH_BUDGET_MS) {
                while (pending.isNotEmpty()) {
                    val arrival = arrivals.receive()
                    pending -= arrival.origin
                    arrival.offer?.let { offers += it }
                    arrival.error?.let { errors += it }
                    if (arrival.instrumental) instrumental = true
                    if (picker.canStop(offers, pending)) break
                }
            }
            jobs.forEach { it.cancel() }
            isrcJob?.cancel()
            arrivals.close()

            val best = picker.pick(offers)
            val recordCount = active.count { it in LyricSourceOrder.RecordOrigins }
            when {
                best != null -> Outcome.Ok(best.result)
                instrumental -> Outcome.Ok(LyricsResult.Instrumental)
                recordCount > 0 && errors.size == recordCount -> Outcome.Err(errors.first())
                else -> Outcome.Ok(LyricsResult.None)
            }
        }

    private suspend fun sourceArrival(
        origin: LyricOrigin,
        track: Track,
        lookup: LyricsLookup,
        isrcJob: kotlinx.coroutines.Deferred<String?>?,
    ): Arrival =
        when (origin) {
            LyricOrigin.YtMusic -> Arrival(origin, offer = ytMusicOffer(track, lookup))
            LyricOrigin.Lrclib, LyricOrigin.Netease, LyricOrigin.Ovh -> recordArrival(origin, lookup)
            else -> Arrival(origin, offer = wordOffer(origin, lookup, isrcJob?.await(), youtubeVideoIdFor(track)))
        }

    private suspend fun wordOffer(
        origin: LyricOrigin,
        lookup: LyricsLookup,
        isrcValue: String?,
        videoId: String?,
    ): LyricOffer? {
        val provider = LyricSourceOrder.wordProviderOf(origin) ?: return null
        if (lookup.title.isEmpty()) return null
        val query =
            WordQuery(
                title = lookup.title,
                artist = lookup.primaryArtist,
                album = lookup.album,
                isrc = isrcValue,
                durationSeconds = lookup.durationSeconds,
                videoId = videoId,
            )
        val found =
            quiet { withTimeoutOrNull(WORD_LYRICS_TOTAL_BUDGET_MS) { runProvider(provider, query) } } ?: return null
        val lines = found.lines
        if (!plausibleFor(lines, query.durationSeconds)) return null
        val hit = WordLyricsHit(provider, lines, lines.any { it.words.isNotEmpty() }, found.attribution)
        val timeMatch =
            if (provider == WordProviderId.YtSubtitle) TimeMatch.Same else wordTimeCheck(lines, query.durationSeconds)
        val grade = if (hit.wordSynced || provider == WordProviderId.YtSubtitle) MatchGrade.Exact else MatchGrade.Close
        return LyricOffer(origin, wordLyricsResult(hit), grade, durationGap = null, timeMatch = timeMatch)
    }

    private suspend fun recordArrival(
        origin: LyricOrigin,
        lookup: LyricsLookup,
    ): Arrival {
        val result =
            guarded {
                when (origin) {
                    LyricOrigin.Lrclib -> records.lrclib(lookup)
                    LyricOrigin.Netease -> records.netease(lookup)
                    else -> records.ovh(lookup)
                }
            }
        val candidates =
            when (result) {
                is Outcome.Err -> return Arrival(origin, error = result.error)
                is Outcome.Ok -> result.value
            }
        val ranked = rankCandidates(candidates, lookup.durationSeconds, lookup.title, lookup.primaryArtist)
        val top = ranked.firstOrNull() ?: return Arrival(origin)
        return when (val lyrics = toLyricsResult(top, ranked.drop(1))) {
            is LyricsResult.Synced, is LyricsResult.Plain ->
                Arrival(
                    origin,
                    offer =
                        LyricOffer(
                            origin,
                            lyrics,
                            gradeRecord(top.trackName, top.artistName, top.durationSeconds, lookup),
                            durationGapOf(top.durationSeconds, lookup),
                        ),
                )
            LyricsResult.Instrumental -> Arrival(origin, instrumental = true)
            LyricsResult.None -> Arrival(origin)
        }
    }

    private suspend fun ytMusicOffer(
        track: Track,
        lookup: LyricsLookup,
    ): LyricOffer? {
        val searchQuery = listOf(lookup.title, lookup.primaryArtist).filter { it.isNotEmpty() }.joinToString(" ")
        val hit =
            quiet {
                withTimeoutOrNull(YT_MUSIC_LYRICS_BUDGET_MS) {
                    yt.find(track, searchQuery) { hits -> pickVideo(hits, lookup) }
                }
            } ?: return null
        val lyrics =
            toLyricsResult(
                LyricCandidate(
                    trackName = hit.title,
                    artistName = hit.artist,
                    durationSeconds = hit.durationSeconds,
                    instrumental = false,
                    plainLyrics = hit.plain,
                    syncedLyrics = hit.synced,
                    origin = LyricOrigin.YtMusic,
                ),
            )
        if (lyrics !is LyricsResult.Synced && lyrics !is LyricsResult.Plain) return null
        return LyricOffer(
            LyricOrigin.YtMusic,
            lyrics,
            gradeRecord(hit.title, hit.artist, hit.durationSeconds, lookup),
            durationGapOf(hit.durationSeconds, lookup),
        )
    }

    private suspend fun fromSource(
        track: Track,
        lookup: LyricsLookup,
        source: LyricSourceId,
    ): AppResult<LyricsResult> {
        source.wordProvider?.let { provider ->
            val hit = quiet { wordLyrics(track, lookup, listOf(provider)) }
            return Outcome.Ok(hit?.let { wordLyricsResult(it) } ?: LyricsResult.None)
        }
        return when (source) {
            LyricSourceId.YtMusic -> Outcome.Ok(ytMusicResult(track, lookup) ?: LyricsResult.None)
            LyricSourceId.Word -> {
                val hit = quiet { wordLyrics(track, lookup, settings.providerPrefs().order) }
                Outcome.Ok(hit?.let { wordLyricsResult(it) } ?: LyricsResult.None)
            }
            LyricSourceId.Lrclib -> recordSources(lookup, RecordSourceId.Lrclib)
            LyricSourceId.Netease -> recordSources(lookup, RecordSourceId.Netease)
            LyricSourceId.Ovh -> recordSources(lookup, RecordSourceId.Ovh)
            else -> Outcome.Ok(LyricsResult.None)
        }
    }

    private suspend fun legacyChain(
        track: Track,
        lookup: LyricsLookup,
        priority: LyricPriority,
    ): AppResult<LyricsResult> {
        if (priority != LyricPriority.Lrclib) {
            val fromYt = ytMusicResult(track, lookup)
            if (fromYt != null) return Outcome.Ok(fromYt)
            return recordSources(lookup, null)
        }
        val others = recordSources(lookup, null)
        val value = others.getOrNull()
        if (value != null && value != LyricsResult.None) return others
        val fromYt = ytMusicResult(track, lookup)
        if (fromYt != null) return Outcome.Ok(fromYt)
        return others
    }

    private suspend fun ytMusicResult(
        track: Track,
        lookup: LyricsLookup,
    ): LyricsResult? {
        val searchQuery = listOf(lookup.title, lookup.primaryArtist).filter { it.isNotEmpty() }.joinToString(" ")
        val hit =
            quiet {
                withTimeoutOrNull(YT_MUSIC_LYRICS_BUDGET_MS) {
                    yt.find(track, searchQuery) { hits -> pickVideo(hits, lookup) }
                }
            } ?: return null
        return toLyricsResult(
            LyricCandidate(
                trackName = hit.title,
                artistName = hit.artist,
                durationSeconds = hit.durationSeconds,
                instrumental = false,
                plainLyrics = hit.plain,
                syncedLyrics = hit.synced,
                origin = LyricOrigin.YtMusic,
            ),
        )
    }

    private fun pickVideo(
        hits: List<YtVideoHit>,
        lookup: LyricsLookup,
    ): YtVideoHit? =
        hits.firstOrNull { h ->
            val duration = lookup.durationSeconds
            val hitDuration = h.durationSeconds
            matchesTrack(h.title, h.artist, lookup.title, lookup.primaryArtist) &&
                (duration == null || hitDuration == null || abs(hitDuration - duration) <= MAX_DURATION_DIFF_S)
        }

    private suspend fun recordSources(
        lookup: LyricsLookup,
        only: RecordSourceId?,
    ): AppResult<LyricsResult> =
        coroutineScope<AppResult<LyricsResult>> {
            val ids = RecordSourceId.entries.filter { only == null || it == only }
            val arrivals = Channel<AppResult<List<LyricCandidate>>>(Channel.UNLIMITED)
            val jobs =
                ids.map { id ->
                    launch {
                        val result =
                            guarded {
                                when (id) {
                                    RecordSourceId.Lrclib -> records.lrclib(lookup)
                                    RecordSourceId.Netease -> records.netease(lookup)
                                    RecordSourceId.Ovh -> records.ovh(lookup)
                                }
                            }
                        arrivals.send(result)
                    }
                }
            val collected = mutableListOf<LyricCandidate>()
            val errors = mutableListOf<MvError>()
            var pending = ids.size
            var sawSynced = false

            fun accept(result: AppResult<List<LyricCandidate>>) {
                pending -= 1
                when (result) {
                    is Outcome.Ok -> {
                        collected += result.value
                        if (result.value.any { it.syncedLyrics.present() }) sawSynced = true
                    }
                    is Outcome.Err -> errors += result.error
                }
            }

            while (pending > 0 && !sawSynced) accept(arrivals.receive())
            if (pending > 0) {
                withTimeoutOrNull(SOURCE_GRACE_MS) {
                    while (pending > 0) accept(arrivals.receive())
                }
            }
            jobs.forEach { it.cancel() }
            arrivals.close()

            val ranked = rankCandidates(collected, lookup.durationSeconds, lookup.title, lookup.primaryArtist)
            when {
                ranked.isNotEmpty() -> Outcome.Ok(toLyricsResult(ranked.first(), ranked.drop(1)))
                errors.size == ids.size -> Outcome.Err(errors.first())
                else -> Outcome.Ok(LyricsResult.None)
            }
        }

    private suspend fun wordLyrics(
        track: Track,
        lookup: LyricsLookup,
        providers: List<WordProviderId>,
    ): WordLyricsHit? {
        if (providers.isEmpty() || lookup.title.isEmpty()) return null
        val query =
            WordQuery(
                title = lookup.title,
                artist = lookup.primaryArtist,
                album = lookup.album,
                isrc = quiet { isrc.resolve(track) },
                durationSeconds = lookup.durationSeconds,
                videoId = youtubeVideoIdFor(track),
            )
        var lineOnly: WordLyricsHit? = null
        val found =
            withTimeoutOrNull(WORD_LYRICS_TOTAL_BUDGET_MS) {
                for (provider in providers) {
                    val answer = quiet { runProvider(provider, query) } ?: continue
                    val lines = answer.lines
                    if (!plausibleFor(lines, query.durationSeconds)) continue
                    val hit = WordLyricsHit(provider, lines, lines.any { it.words.isNotEmpty() }, answer.attribution)
                    if (hit.wordSynced) return@withTimeoutOrNull hit
                    if (lineOnly == null) lineOnly = hit
                }
                null
            }
        return found ?: lineOnly
    }

    private suspend fun runProvider(
        provider: WordProviderId,
        query: WordQuery,
    ): AttributedLines? {
        val found =
            when (provider) {
                WordProviderId.LyricsPlus -> viaLyricsPlus(query)?.let { AttributedLines(it) }
                WordProviderId.BetterLyrics -> viaBetterLyrics(query)?.let { AttributedLines(it) }
                WordProviderId.SimpMusic -> word.simpMusic(query).getOrNull()?.let { AttributedLines(it) }
                WordProviderId.Kugou -> word.kugou(query).getOrNull()?.let { AttributedLines(it) }
                WordProviderId.Unison -> word.unison(query).getOrNull()
                WordProviderId.QqMusic -> word.qqMusic(query).getOrNull()?.let { AttributedLines(it) }
                WordProviderId.LrcRed -> word.lrcRed(query).getOrNull()
                WordProviderId.YtSubtitle -> captions(query, auto = false)
                WordProviderId.YtAutoCaption -> captions(query, auto = true)
            }
        return found?.takeIf { it.lines.isNotEmpty() }
    }

    private suspend fun captions(
        query: WordQuery,
        auto: Boolean,
    ): AttributedLines? {
        val videoId = query.videoId ?: return null
        return word.youtubeCaptions(videoId, auto).getOrNull()?.let { AttributedLines(it) }
    }

    private suspend fun viaLyricsPlus(query: WordQuery): List<LyricLine>? {
        val fromBinimum = word.binimumTtml(query).getOrNull()?.let { parseTtml(it) }?.takeIf { it.isNotEmpty() }
        if (fromBinimum != null && plausibleFor(fromBinimum, query.durationSeconds)) return fromBinimum
        return word.lyricsPlus(query).getOrNull()
    }

    private suspend fun viaBetterLyrics(query: WordQuery): List<LyricLine>? =
        word.betterLyricsTtml(query).getOrNull()?.let { parseTtml(it) }?.takeIf { it.isNotEmpty() }
}
