package id.my.aurely.shared.domain.source

import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.audio.DirectDownloadHandoff
import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.audio.durationFit
import id.my.aurely.shared.domain.audio.isLikelyClip
import id.my.aurely.shared.domain.audio.isLikelyPodcastClip
import id.my.aurely.shared.domain.audio.podcastDurationFit
import id.my.aurely.shared.domain.audio.podcastDurationProblem
import id.my.aurely.shared.domain.audio.strictDurationProblem
import id.my.aurely.shared.domain.track.extractSpotifyTrackLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.min

enum class ResolveOutcome {
    Ok,

    Timeout,

    Failed,

    Rejected,

    NoMatch,
}

data class ResolvedMatch(
    val audio: ResolvedAudio,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val spotifyUrl: String,
)

data class MatchResult(
    val match: ResolvedMatch?,
    val outcome: ResolveOutcome,
)

data class ResolveOptions(
    val strict: Boolean = false,
    val quality: DownloadQuality = DownloadQuality.High,
    val avoid: Set<AudioSourceId> = emptySet(),
    val searchOnly: Boolean = false,
)

class ResolveCache(
    private val clock: Clock,
) {
    private class Entry(
        val match: ResolvedMatch,
        val untilMs: Long,
    )

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()

    suspend fun get(key: String): ResolvedMatch? =
        mutex.withLock {
            val hit = entries[key] ?: return@withLock null
            if (clock.nowMs() >= hit.untilMs) {
                entries.remove(key)
                null
            } else {
                hit.match
            }
        }

    suspend fun put(
        key: String,
        match: ResolvedMatch,
        streamExpiresAtMs: Long?,
    ) = mutex.withLock {
        val now = clock.nowMs()
        entries.entries.removeAll { now >= it.value.untilMs }
        val limit = if (streamExpiresAtMs != null) streamExpiresAtMs - SAFETY_MS else now + MAX_MS
        val until = min(now + MAX_MS, limit)
        if (until > now) entries[key] = Entry(match, until)
    }

    suspend fun forget(wanted: WantedTrack) =
        mutex.withLock {
            val key = cacheKeyOf(wanted)
            entries.remove(key)
            entries.keys.removeAll { it.startsWith("$key|q:") }
        }

    companion object {
        const val MAX_MS = 30 * 60_000L
        const val SAFETY_MS = 60_000L

        fun cacheKeyOf(wanted: WantedTrack): String = "${wanted.title}|${wanted.artists}".lowercase()
    }
}

class SourceMatcher(
    private val plugins: List<SourcePlugin>,
    private val probe: AudioProbe,
    private val clock: Clock,
    private val preparer: PlayableUrlPreparer = PlayableUrlPreparer { it.url },
    private val aliasProvider: AliasProvider = AliasProvider.None,
    private val pins: ManualPinLookup = ManualPinLookup { null },
    private val tier: NetworkTierProvider = NetworkTierProvider { NetworkTier.Good },
    private val observer: ResolveObserver = ResolveObserver.None,
    private val isEnabled: (pluginId: String) -> Boolean = { true },
    private val links: LearnedLinks = LearnedLinks.None,
    val cache: ResolveCache = ResolveCache(clock),
) {
    suspend fun resolve(
        wanted: WantedTrack,
        options: ResolveOptions = ResolveOptions(),
    ): MatchResult {
        val started = clock.nowMs()
        val result = resolveInternal(wanted, options)
        emit(ResolveEvent.Finished(result.outcome, clock.nowMs() - started))
        return result
    }

    private suspend fun resolveInternal(
        wanted: WantedTrack,
        options: ResolveOptions,
    ): MatchResult {
        val expected = wanted.durationSeconds?.toDouble()
        val pin = pins.pinFor(wanted) ?: wanted.podcastPickFromId()
        if (pin != null) {
            if (options.searchOnly) return MatchResult(null, ResolveOutcome.Ok)
            val pinned = resolvePick(pin, options.quality)
            if (!pinnedVideoIsOtherVersion(wanted, pin, pinned, expected)) return pinned
            val own = resolveOwnRecording(wanted, options)
            if (own != null) return own
            val automatic = resolveAutomatic(wanted, options, expected)
            return if (automatic.match != null) automatic else pinned
        }
        if (!options.searchOnly) {
            resolveOwnRecording(wanted, options)?.let { return it }
            resolveLearned(wanted, options, expected)?.let { return it }
        }
        return resolveAutomatic(wanted, options, expected)
    }

    private suspend fun resolveOwnRecording(
        wanted: WantedTrack,
        options: ResolveOptions,
    ): MatchResult? {
        val pick = wanted.ytmSongPickFromId() ?: return null
        if (AudioSourceId.plugin(pick.pluginId) in options.avoid || !isEnabled(pick.pluginId)) return null
        val result = resolvePick(pick, options.quality, manual = false)
        return result.takeIf { it.match != null }
    }

    private suspend fun resolveLearned(
        wanted: WantedTrack,
        options: ResolveOptions,
        expected: Double?,
    ): MatchResult? {
        if (wanted.podcast || expected == null) return null
        val link = links.linkFor(wanted) ?: return null
        val plugin = plugins.firstOrNull { it.id == link.pluginId }
        if (plugin == null || !isEnabled(plugin.id) || AudioSourceId.plugin(plugin.id) in options.avoid) return null
        val hit = SourceHit(link.videoId, wanted.title, wanted.artists, wanted.album, expected, "")
        val result = resolvePick(ManualPick(plugin.id, plugin.displayName, hit), options.quality, manual = false)
        val actual = result.match?.audio?.probedDurationSeconds
        if (result.match == null || actual == null) return null
        if (strictDurationProblem(actual, expected) != null) {
            links.forget(wanted)
            return null
        }
        return result
    }

    private fun pinnedVideoIsOtherVersion(
        wanted: WantedTrack,
        pin: ManualPick,
        pinned: MatchResult,
        expected: Double?,
    ): Boolean {
        if (wanted.podcast || pin.pluginId != VIDEO_PLUGIN_ID) return false
        val actual = pinned.match?.audio?.probedDurationSeconds ?: return false
        return expected != null && strictDurationProblem(actual, expected) != null
    }

    private suspend fun resolveAutomatic(
        wanted: WantedTrack,
        options: ResolveOptions,
        expected: Double?,
    ): MatchResult {
        val quality = if (options.strict) options.quality else DownloadQuality.High
        val baseKey = ResolveCache.cacheKeyOf(wanted)
        val key = if (quality == DownloadQuality.High) baseKey else "$baseKey|q:${quality.name.lowercase()}"
        val cached = cache.get(key)
        if (cached != null && cacheStillValid(wanted, cached, options, expected)) {
            emit(ResolveEvent.CacheHit(cached.audio.source?.value))
            return MatchResult(cached, ResolveOutcome.Ok)
        }
        val budget = if (options.searchOnly) checkBudgetMs(expected) else pluginBudgetMs(options.strict, tier.tier())
        return withTimeoutOrNull(budget) { search(wanted, options, expected, quality, key) }
            ?: MatchResult(null, ResolveOutcome.Timeout)
    }

    private suspend fun cacheStillValid(
        wanted: WantedTrack,
        cached: ResolvedMatch,
        options: ResolveOptions,
        expected: Double?,
    ): Boolean {
        val probed = cached.audio.probedDurationSeconds
        val info = MatchCandidate(cached.title, cached.artist, clockSecondsOf(probed), "")
        return !isUnwantedInstrumental(wanted, cached.title) &&
            scoreWithAliases(wanted, info, false, probed, aliasProvider.peek(wanted)) >= ACCEPT_SCORE &&
            (cached.audio.source == null || cached.audio.source !in options.avoid) &&
            (!options.strict || strictProblem(wanted, cached.asCandidate(), probed, expected) == null)
    }

    private fun ResolvedMatch.asCandidate(): MatchCandidate =
        MatchCandidate(title, artist, clockSecondsOf(audio.probedDurationSeconds), spotifyUrl)

    private fun strictProblem(
        wanted: WantedTrack,
        info: MatchCandidate,
        actual: Double?,
        expected: Double?,
    ): String? =
        metadataMismatch(wanted, info) ?: if (wanted.podcast) podcastDurationProblem(actual, expected) else strictDurationProblem(actual, expected)

    private suspend fun search(
        wanted: WantedTrack,
        options: ResolveOptions,
        expected: Double?,
        quality: DownloadQuality,
        key: String,
    ): MatchResult =
        coroutineScope {
            val queries = buildSearchQueries(wanted)
            val spotifyUrl = extractSpotifyTrackLink(wanted.url.orEmpty()).orEmpty()
            val aliasJob: Deferred<List<TrackAlias>> =
                async {
                    try {
                        aliasProvider.fetch(wanted)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (ignored: Exception) {
                        emptyList()
                    }
                }
            var aliases: List<TrackAlias> = emptyList()
            var hadFailure = false
            var sawCandidate = false
            try {
                for (plugin in plugins) {
                    if (!isEnabled(plugin.id) || AudioSourceId.plugin(plugin.id) in options.avoid) continue
                    if (!plugin.supports(wanted)) continue
                    try {
                        val seen = HashSet<String>()
                        val queue = queries.toMutableList()
                        var aliasesQueued = false
                        var qi = 0
                        while (qi < queue.size) {
                            val found = plugin.search(queue[qi])
                            emit(ResolveEvent.Searched(plugin.id, qi, found.size))
                            aliases = aliasJob.within(if (qi == 0) ALIAS_WAIT_FIRST_MS else 0L)
                            val ranked = rankHits(wanted, found, seen, aliases, options.strict)
                            for (candidate in ranked) {
                                sawCandidate = true
                                emit(ResolveEvent.Candidate(plugin.id, candidate.score))
                                val streams =
                                    orderStreamsForQuality(plugin.streams(candidate.hit.id), quality)
                                        .take(MAX_STREAMS_PER_CANDIDATE)
                                for (stream in streams) {
                                    val playable = preparer.prepare(stream)
                                    val actual =
                                        probe.probeDurationSeconds(
                                            playable,
                                            probeTimeoutMs(options.strict, tier.tier(), options.searchOnly),
                                        )
                                    if (actual == null) {
                                        hadFailure = true
                                        emit(ResolveEvent.StreamRejected(plugin.id, StreamRejection.Unreadable))
                                        continue
                                    }
                                    val clip = if (wanted.podcast) isLikelyPodcastClip(actual, expected) else isLikelyClip(actual, expected)
                                    if (clip) {
                                        emit(ResolveEvent.StreamRejected(plugin.id, StreamRejection.Clip))
                                        continue
                                    }
                                    val fit = if (wanted.podcast) podcastDurationFit(actual, expected) else durationFit(actual, expected)
                                    val withinTolerance =
                                        candidate.tolerant && expected != null &&
                                            abs(actual - expected) <= GAP_DURATION_TOLERANCE_S
                                    if (fit != null && fit < 0.7 && !withinTolerance) {
                                        emit(ResolveEvent.StreamRejected(plugin.id, StreamRejection.DurationMismatch))
                                        continue
                                    }
                                    val hit = candidate.hit
                                    val match =
                                        ResolvedMatch(
                                            audio =
                                                ResolvedAudio(
                                                    streamUrl = playable,
                                                    source = AudioSourceId.plugin(plugin.id),
                                                    loudnessDb = stream.loudnessDb,
                                                    probedDurationSeconds = actual,
                                                    manualPick = false,
                                                    formatMime = stream.mime,
                                                    bitrate = stream.bitrate,
                                                    sourceCodec = stream.sourceCodec,
                                                    sourceSampleRateHz = stream.sourceSampleRateHz,
                                                    sourceChannels = stream.sourceChannels,
                                                    sourceBitDepth = stream.sourceBitDepth,
                                                    sourceQuality = stream.sourceQuality,
                                                    handoff =
                                                        DirectDownloadHandoff(
                                                            directUrl = stream.url,
                                                            userAgent = stream.userAgent,
                                                            videoId = if (plugin.isYoutube) hit.id else null,
                                                        ),
                                                ),
                                            title = hit.title,
                                            artist = hit.artist,
                                            album = hit.album,
                                            coverUrl = hit.coverUrl,
                                            spotifyUrl = spotifyUrl,
                                        )
                                    val strictFail =
                                        options.strict &&
                                            strictProblem(wanted, match.asCandidate(), actual, expected) != null
                                    if (strictFail) {
                                        emit(ResolveEvent.StreamRejected(plugin.id, StreamRejection.Strict))
                                        continue
                                    }
                                    emit(ResolveEvent.Accepted(plugin.id, candidate.score, actual))
                                    cache.put(key, match, stream.expiresAtMs)
                                    if (!wanted.podcast && fit == 1.0 && !hit.isOtherVersion && plugin.isYoutube) {
                                        links.remember(wanted, LearnedLink(plugin.id, hit.id))
                                    }
                                    return@coroutineScope MatchResult(match, ResolveOutcome.Ok)
                                }
                            }
                            if (qi == queue.size - 1 && !aliasesQueued) {
                                aliasesQueued = true
                                aliases = aliasJob.within(ALIAS_WAIT_LAST_MS)
                                queue.addAll(aliasQueries(aliases, queue))
                            }
                            qi += 1
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        hadFailure = true
                        emit(ResolveEvent.PluginFailed(plugin.id, e::class.simpleName ?: "Exception"))
                    }
                }
                val outcome =
                    when {
                        hadFailure -> ResolveOutcome.Failed
                        sawCandidate -> ResolveOutcome.Rejected
                        else -> ResolveOutcome.NoMatch
                    }
                MatchResult(null, outcome)
            } finally {
                aliasJob.cancel()
            }
        }

    suspend fun resolvePick(
        pick: ManualPick,
        quality: DownloadQuality = DownloadQuality.High,
        manual: Boolean = true,
    ): MatchResult {
        val plugin = plugins.firstOrNull { it.id == pick.pluginId } ?: return MatchResult(null, ResolveOutcome.NoMatch)
        return withTimeoutOrNull(PLUGIN_BUDGET_STRICT_MS) {
            try {
                val streams =
                    orderStreamsForQuality(plugin.streams(pick.hit.id), quality).take(MAX_STREAMS_PER_CANDIDATE)
                if (streams.isEmpty()) return@withTimeoutOrNull MatchResult(null, ResolveOutcome.Failed)
                var fallback: ResolvedMatch? = null
                for (stream in streams) {
                    val playable = preparer.prepare(stream)
                    val actual = probe.probeDurationSeconds(playable, probeTimeoutMs(true, tier.tier(), false))
                    val hit = pick.hit
                    val match =
                        ResolvedMatch(
                            audio =
                                ResolvedAudio(
                                    streamUrl = playable,
                                    source = AudioSourceId.plugin(plugin.id),
                                    loudnessDb = stream.loudnessDb,
                                    probedDurationSeconds = actual,
                                    manualPick = manual,
                                    formatMime = stream.mime,
                                    bitrate = stream.bitrate,
                                    sourceCodec = stream.sourceCodec,
                                    sourceSampleRateHz = stream.sourceSampleRateHz,
                                    sourceChannels = stream.sourceChannels,
                                    sourceBitDepth = stream.sourceBitDepth,
                                    sourceQuality = stream.sourceQuality,
                                    handoff =
                                        DirectDownloadHandoff(
                                            stream.url,
                                            stream.userAgent,
                                            if (plugin.isYoutube) hit.id else null,
                                        ),
                                ),
                            title = hit.title,
                            artist = hit.artist,
                            album = hit.album,
                            coverUrl = hit.coverUrl,
                            spotifyUrl = "",
                        )
                    if (actual != null) return@withTimeoutOrNull MatchResult(match, ResolveOutcome.Ok)
                    if (fallback == null) fallback = match
                }
                MatchResult(fallback, ResolveOutcome.Ok)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(ResolveEvent.PluginFailed(plugin.id, e::class.simpleName ?: "Exception"))
                MatchResult(null, ResolveOutcome.Failed)
            }
        } ?: MatchResult(null, ResolveOutcome.Timeout)
    }

    private suspend fun Deferred<List<TrackAlias>>.within(ms: Long): List<TrackAlias> =
        when {
            isCompleted -> await()
            ms <= 0L -> emptyList()
            else -> withTimeoutOrNull(ms) { await() } ?: emptyList()
        }

    private fun emit(event: ResolveEvent) {
        try {
            observer.onEvent(event)
        } catch (ignored: Exception) {
        }
    }

    private companion object {
        const val VIDEO_PLUGIN_ID = "ytvideo"
        const val ALIAS_WAIT_FIRST_MS = 1_500L
        const val ALIAS_WAIT_LAST_MS = 2_500L
    }
}
