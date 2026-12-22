package id.my.aurely.shared.data.source

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.dto.YoutubeHitDto
import id.my.aurely.shared.data.dto.YoutubeStreamDto
import id.my.aurely.shared.data.remote.YOUTUBE_PLAYER_CLIENTS
import id.my.aurely.shared.data.remote.YOUTUBE_REJECT_PAUSE_MS
import id.my.aurely.shared.data.remote.YoutubeApi
import id.my.aurely.shared.data.remote.orderedYoutubeClients
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.source.SourceHit
import id.my.aurely.shared.domain.source.SourcePlugin
import id.my.aurely.shared.data.dto.YoutubeVideoStreamDto
import id.my.aurely.shared.data.dto.withLowerSteps
import id.my.aurely.shared.domain.source.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SourceRequestException(
    val kind: String,
) : Exception(kind)

const val YOUTUBE_VISITOR_KEY = "mv:plugin:ytmusic:visitor"

class YoutubeStreamSession(
    private val api: YoutubeApi,
    private val store: KeyValueStore,
    private val clock: Clock,
) {
    private val visitorLock = Mutex()
    private var visitor: String? = null
    private val rejectedUntil = MutableStateFlow<Map<String, Long>>(emptyMap())

    fun markClientRejected(userAgent: String?) {
        if (userAgent == null || YOUTUBE_PLAYER_CLIENTS.none { it.userAgent == userAgent }) return
        val until = clock.nowMs() + YOUTUBE_REJECT_PAUSE_MS
        rejectedUntil.update { it + (userAgent to until) }
    }

    suspend fun streams(videoId: String): List<StreamSource> {
        var visitorData = cachedVisitor() ?: refreshVisitor()
        var lastError = SourceRequestException("no_audio_stream")
        var first = true
        var withoutOpus: List<StreamSource>? = null
        for (client in orderedYoutubeClients(rejectedUntil.value, clock.nowMs())) {
            when (val result = api.playerStreams(client, videoId, visitorData)) {
                is Outcome.Ok -> {
                    if (result.value.isNotEmpty()) {
                        val list = result.value.map { it.toSource() }
                        if (list.any { it.mime.contains("opus", ignoreCase = true) }) return list
                        if (withoutOpus == null) withoutOpus = list
                    }
                }
                is Outcome.Err -> {
                    throwIfCancelled(result.error)
                    lastError = SourceRequestException(errorKind(result.error))
                    if (first) visitorData = refreshVisitor() ?: visitorData
                }
            }
            first = false
        }
        withoutOpus?.let { return it }
        throw lastError
    }

    suspend fun videoStream(
        videoId: String,
        excluded: Set<String> = emptySet(),
    ): YoutubeVideoStreamDto? {
        val visitorData = cachedVisitor() ?: refreshVisitor()
        for (client in orderedYoutubeClients(rejectedUntil.value, clock.nowMs())) {
            if (client.userAgent in excluded) continue
            when (val result = api.playerVideoStreams(client, videoId, visitorData)) {
                is Outcome.Ok ->
                    result.value.firstOrNull()?.let { candidate ->
                        val status = api.probeStatus(candidate.url, candidate.userAgent)
                        if (status == null || status in 200..299) return candidate.withLowerSteps(result.value)
                    }
                is Outcome.Err -> throwIfCancelled(result.error)
            }
        }
        return null
    }

    private suspend fun cachedVisitor(): String? =
        visitorLock.withLock {
            visitor ?: store.get(YOUTUBE_VISITOR_KEY)?.takeIf { it.isNotEmpty() }.also { visitor = it }
        }

    private suspend fun refreshVisitor(): String? {
        val fresh = (api.visitorData() as? Outcome.Ok)?.value?.takeIf { it.isNotEmpty() } ?: return null
        visitorLock.withLock { visitor = fresh }
        store.set(YOUTUBE_VISITOR_KEY, fresh)
        return fresh
    }
}

class YoutubeSources(
    val plugins: List<SourcePlugin>,
    val session: YoutubeStreamSession,
)

fun youtubeSources(
    api: YoutubeApi,
    store: KeyValueStore,
    clock: Clock,
): YoutubeSources {
    val session = YoutubeStreamSession(api, store, clock)
    return YoutubeSources(
        plugins =
            listOf(
                YoutubeSourcePlugin("ytmusic", "YouTube Music", session) { api.searchSongs(it) },
                YoutubeSourcePlugin("ytvideo", "YouTube", session) { api.searchVideos(it) },
            ),
        session = session,
    )
}

class YoutubeSourcePlugin(
    override val id: String,
    override val displayName: String,
    private val session: YoutubeStreamSession,
    private val searchCall: suspend (query: String) -> AppResult<List<YoutubeHitDto>>,
) : SourcePlugin {
    override suspend fun search(query: String): List<SourceHit> =
        when (val result = searchCall(query)) {
            is Outcome.Ok -> result.value.map { it.toHit() }
            is Outcome.Err -> {
                throwIfCancelled(result.error)
                throw SourceRequestException(errorKind(result.error))
            }
        }

    override suspend fun streams(hitId: String): List<StreamSource> = session.streams(hitId)
}

private fun YoutubeHitDto.toHit(): SourceHit =
    SourceHit(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationSeconds = durationSec?.toDouble(),
        coverUrl = cover,
        videoType = videoType,
    )

private fun YoutubeStreamDto.toSource(): StreamSource =
    StreamSource(
        url = url,
        bitrate = bitrate.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        mime = mime,
        userAgent = userAgent,
        expiresAtMs = expiresAtMs,
        loudnessDb = loudnessDb,
    )

private fun throwIfCancelled(error: MvError) {
    if (error is MvError.Cancelled) throw CancellationException("dibatalkan")
}

private fun errorKind(error: MvError): String =
    when (error) {
        is MvError.Network -> if (error.timedOut) "timeout" else "network"
        is MvError.BadResponse -> error.detail
        MvError.Unsupported -> "unsupported"
        else -> "error"
    }
