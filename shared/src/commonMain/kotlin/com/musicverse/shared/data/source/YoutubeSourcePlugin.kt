package com.musicverse.shared.data.source

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.YoutubeHitDto
import com.musicverse.shared.data.dto.YoutubeStreamDto
import com.musicverse.shared.data.remote.YOUTUBE_PLAYER_CLIENTS
import com.musicverse.shared.data.remote.YOUTUBE_REJECT_PAUSE_MS
import com.musicverse.shared.data.remote.YoutubeApi
import com.musicverse.shared.data.remote.orderedYoutubeClients
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.SourcePlugin
import com.musicverse.shared.data.dto.YoutubeVideoStreamDto
import com.musicverse.shared.data.dto.withLowerSteps
import com.musicverse.shared.domain.source.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Kegagalan sementara dari penyedia sumber (jaringan, respons rusak, tak ada stream). Hanya membawa KODE galat
 * ([kind]), tidak pernah URL atau isi respons. Resolver menganggapnya "penyedia gagal" (hasil `Failed`, boleh diulang).
 */
class SourceRequestException(
    val kind: String,
) : Exception(kind)

/** Kunci penyimpanan `visitorData` anonim; sama dengan legacy supaya satu nama dikenal di Cadangan (kelas Cache). */
const val YOUTUBE_VISITOR_KEY = "mv:plugin:ytmusic:visitor"

/**
 * Keadaan bersama pengambil stream YouTube (legacy: variabel modul `plugins/ytmusic.ts`): `visitorData` yang
 * di-cache (memori + [KeyValueStore]) dan klien yang baru ditolak server video. Dipakai bersama plugin `ytmusic`
 * dan `ytvideo` (keduanya memakai `getYoutubeStreams` yang sama di legacy). Aman dari beberapa coroutine.
 */
class YoutubeStreamSession(
    private val api: YoutubeApi,
    private val store: KeyValueStore,
    private val clock: Clock,
) {
    private val visitorLock = Mutex()
    private var visitor: String? = null
    private val rejectedUntil = MutableStateFlow<Map<String, Long>>(emptyMap())

    /**
     * Dipanggil saat URL stream dari klien ber-[userAgent] ditolak server video (401/403/410) SETELAH berhasil
     * di-resolve (padanan `markClientRejected`). Klien itu dilewati [YOUTUBE_REJECT_PAUSE_MS] supaya resolve
     * berikutnya memakai klien lain. User-Agent yang tidak dikenal diabaikan.
     */
    fun markClientRejected(userAgent: String?) {
        if (userAgent == null || YOUTUBE_PLAYER_CLIENTS.none { it.userAgent == userAgent }) return
        val until = clock.nowMs() + YOUTUBE_REJECT_PAUSE_MS
        rejectedUntil.update { it + (userAgent to until) }
    }

    /** Padanan `getStreams`: coba klien berurutan sampai ada yang memberi stream audio; semuanya gagal = melempar. */
    suspend fun streams(videoId: String): List<StreamSource> {
        var visitorData = cachedVisitor() ?: refreshVisitor()
        var lastError = SourceRequestException("no_audio_stream")
        var first = true
        // Cadangan: daftar pertama yang tidak punya Opus (mis. klien bergaya Safari hanya memberi M4A/AAC). Klien berikutnya
        // tetap dicoba supaya Opus (kualitas lebih baik) tidak terlewat; bila tak ada yang punya Opus, AAC ini dipakai.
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
                    // Gagal pada klien pertama biasanya karena visitorData basi: ambil ulang sekali (legacy).
                    if (first) visitorData = refreshVisitor() ?: visitorData
                }
            }
            first = false
        }
        withoutOpus?.let { return it }
        throw lastError
    }

    /**
     * Stream video terbaik untuk mode Video (sampul jadi video), atau null bila tidak ada klien yang memberinya.
     * Memakai urutan klien dan `visitorData` yang sama dengan [streams]; galat jaringan/status per klien dilewati
     * (mode Video hanya pemanis, jadi tidak melempar). Pembatalan coroutine tetap diteruskan.
     */
    suspend fun videoStream(
        videoId: String,
        /** User-Agent klien yang URL videonya sudah gagal diputar; dilewati. Tidak memengaruhi urutan klien audio. */
        excluded: Set<String> = emptySet(),
    ): YoutubeVideoStreamDto? {
        val visitorData = cachedVisitor() ?: refreshVisitor()
        for (client in orderedYoutubeClients(rejectedUntil.value, clock.nowMs())) {
            if (client.userAgent in excluded) continue
            when (val result = api.playerVideoStreams(client, videoId, visitorData)) {
                is Outcome.Ok ->
                    result.value.firstOrNull()?.let { candidate ->
                        // URL video sebuah klien bisa ditolak googlevideo (403) padahal URL audionya jalan. Diuji dulu
                        // di sini (2 byte), jadi klien yang ditolak dilewati TANPA pemutar sempat galat dan muat ulang.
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

    /** Padanan `fetchVisitor`: galat apa pun = null (tanpa visitorData masih bisa dicoba). */
    private suspend fun refreshVisitor(): String? {
        val fresh = (api.visitorData() as? Outcome.Ok)?.value?.takeIf { it.isNotEmpty() } ?: return null
        visitorLock.withLock { visitor = fresh }
        store.set(YOUTUBE_VISITOR_KEY, fresh)
        return fresh
    }
}

/** Plugin YouTube Music (`ytmusic`) dan YouTube biasa (`ytvideo`); urutan = urutan legacy (`registry.ts`). */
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

/**
 * Satu penyedia YouTube. Pencarian = [search] (lagu YouTube Music atau video YouTube); stream = [session] bersama.
 * Gagal = melempar [SourceRequestException]; pembatalan merambat apa adanya.
 */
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

/** Kode galat aman untuk log (tanpa URL/badan): `timeout`, `network`, `http_403`, `player_LOGIN_REQUIRED`, dst. */
private fun errorKind(error: MvError): String =
    when (error) {
        is MvError.Network -> if (error.timedOut) "timeout" else "network"
        is MvError.BadResponse -> error.detail
        MvError.Unsupported -> "unsupported"
        else -> "error"
    }
