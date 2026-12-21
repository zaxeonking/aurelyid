package com.musicverse.shared.data.source

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.ItunesRowDto
import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.SourcePlugin
import com.musicverse.shared.domain.source.StreamSource
import com.musicverse.shared.domain.source.WantedTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Id penyedia: kunci `plugin:applepodcast` di daftar `avoid` dan di log. */
const val APPLE_PODCAST_PLUGIN_ID = "applepodcast"

private const val REMEMBER_MAX = 80

/**
 * Cadangan audio untuk EPISODE PODCAST bila YouTube Music/YouTube tidak punya: katalog Apple Podcasts lewat iTunes
 * Search (publik, tanpa akun). `episodeUrl` adalah berkas audio PENUH dari umpan RSS acara (mp3/m4a biasa, tanpa DRM),
 * jadi lolos pemeriksaan klip/durasi seperti sumber lain.
 *
 * Sengaja HANYA untuk podcast ([supports]): lagu musik Apple Music tidak punya audio penuh yang bisa diambil
 * (hanya cuplikan 30 dtk dan stream FairPlay), jadi tidak dijadikan sumber lagu.
 *
 * Gagal = melempar [SourceRequestException] (kode saja, tanpa URL); pembatalan merambat apa adanya.
 */
class ApplePodcastSourcePlugin(
    private val api: ItunesApi,
    private val storefronts: List<String> = listOf("us", "id"),
) : SourcePlugin {
    override val id: String = APPLE_PODCAST_PLUGIN_ID
    override val displayName: String = "Apple Podcasts"

    // id episode -> URL audio dari hasil pencarian terakhir, supaya streams() tidak perlu jaringan lagi.
    private val remembered = MutableStateFlow<Map<String, String>>(emptyMap())

    override fun supports(wanted: WantedTrack): Boolean = wanted.podcast

    override suspend fun search(query: String): List<SourceHit> {
        val perStore: List<AppResult<List<ItunesRowDto>>> =
            coroutineScope {
                storefronts.map { country -> async { api.searchPodcastEpisodeRows(query, country) } }
                    .map { it.await() }
            }
        val rows = ArrayList<ItunesRowDto>()
        var firstError: MvError? = null
        for (result in perStore) {
            when (result) {
                is Outcome.Ok -> rows += result.value
                is Outcome.Err -> {
                    if (result.error is MvError.Cancelled) throw CancellationException("dibatalkan")
                    if (firstError == null) firstError = result.error
                }
            }
        }
        // Semua storefront gagal = gangguan nyata; sebagian berhasil (walau kosong) = pencarian biasa.
        if (rows.isEmpty() && firstError != null && perStore.none { it is Outcome.Ok }) {
            throw SourceRequestException(errorKind(firstError))
        }
        val seen = HashSet<String>()
        val hits = ArrayList<SourceHit>()
        val urls = LinkedHashMap<String, String>()
        for (row in rows) {
            val hit = row.toHit() ?: continue
            if (!seen.add(hit.id)) continue
            hits += hit
            row.episodeUrl?.takeIf { it.isNotBlank() }?.let { urls[hit.id] = it }
        }
        remember(urls)
        return hits
    }

    override suspend fun streams(hitId: String): List<StreamSource> {
        val url = remembered.value[hitId] ?: lookupEpisodeUrl(hitId) ?: throw SourceRequestException("no_audio_stream")
        return listOf(
            StreamSource(
                url = url,
                bitrate = 0,
                mime = mimeOf(url),
                userAgent = null,
                expiresAtMs = null,
                loudnessDb = null,
            ),
        )
    }

    private suspend fun lookupEpisodeUrl(hitId: String): String? {
        var failed: MvError? = null
        for (country in storefronts) {
            when (val r = api.lookupRows(hitId, country)) {
                is Outcome.Ok -> {
                    r.value.firstOrNull { it.trackId == hitId && !it.episodeUrl.isNullOrBlank() }
                        ?.episodeUrl
                        ?.let { return it }
                }
                is Outcome.Err -> {
                    if (r.error is MvError.Cancelled) throw CancellationException("dibatalkan")
                    failed = r.error
                }
            }
        }
        if (failed != null) throw SourceRequestException(errorKind(failed))
        return null
    }

    private fun remember(urls: Map<String, String>) {
        if (urls.isEmpty()) return
        remembered.update { old ->
            val merged = LinkedHashMap(old)
            merged.putAll(urls)
            if (merged.size <= REMEMBER_MAX) {
                merged
            } else {
                // Buang yang paling lama (urutan sisip LinkedHashMap).
                merged.entries.toList().takeLast(REMEMBER_MAX).associate { it.key to it.value }
            }
        }
    }
}

/** Baris iTunes -> hit; artis/album = nama acara (sama seperti episode `ytpod:`). Tanpa id/judul/audio = null. */
internal fun ItunesRowDto.toHit(): SourceHit? {
    val id = trackId?.takeIf { it.isNotBlank() } ?: return null
    val title = trackName?.takeIf { it.isNotBlank() } ?: return null
    if (episodeUrl.isNullOrBlank()) return null
    val show = collectionName.orEmpty().ifBlank { artistName.orEmpty() }
    return SourceHit(
        id = id,
        title = title,
        artist = show,
        album = show,
        durationSeconds = trackTimeMillis?.takeIf { it > 0 }?.let { it / 1000.0 },
        coverUrl = artworkUrl600 ?: artworkUrl100.orEmpty(),
    )
}

private fun mimeOf(url: String): String {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return when {
        path.endsWith(".m4a") || path.endsWith(".mp4") || path.endsWith(".aac") -> "audio/mp4"
        path.endsWith(".ogg") || path.endsWith(".opus") -> "audio/ogg"
        path.endsWith(".wav") -> "audio/wav"
        else -> "audio/mpeg"
    }
}

private fun errorKind(error: MvError): String =
    when (error) {
        is MvError.Network -> if (error.timedOut) "timeout" else "network"
        is MvError.BadResponse -> error.detail
        MvError.Unsupported -> "unsupported"
        else -> "error"
    }
