package com.musicverse.shared.animatedcover

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.ItunesRowDto
import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.sync.remote.artistMatches
import com.musicverse.shared.sync.remote.titleMatches
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

/** Selisih durasi terbesar antara lagu dan video musik Apple agar dianggap video lagu yang sama. */
private const val MAX_DURATION_DIFF_SEC = 6

private val HTTPS_HOST = Regex("^https://([^/?#:]+)")

/** Hanya media dari CDN Apple (`*.apple.com`, `*.mzstatic.com`) lewat https yang dipercaya. */
internal fun isTrustedAppleMediaUrl(url: String): Boolean {
    val host = HTTPS_HOST.find(url)?.groupValues?.get(1)?.lowercase() ?: return false
    return host == "apple.com" || host.endsWith(".apple.com") || host == "mzstatic.com" || host.endsWith(".mzstatic.com")
}

/**
 * Pilih klip video musik Apple untuk lagu dari [rows] (hasil iTunes `entity=musicVideo`), atau null bila tidak yakin.
 * Sengaja KETAT (lebih baik tanpa klip daripada klip yang salah): baris harus `music-video` ber-`previewUrl` tepercaya,
 * judul dan artis cocok, dan durasi dalam [MAX_DURATION_DIFF_SEC] detik bila keduanya diketahui.
 */
internal fun pickAppleMusicVideo(
    rows: List<ItunesRowDto>,
    title: String,
    artist: String,
    durationSec: Int?,
): String? =
    rows
        .firstOrNull { row ->
            val url = row.previewUrl
            val name = row.trackName
            val by = row.artistName
            row.kind == "music-video" &&
                url != null && isTrustedAppleMediaUrl(url) &&
                name != null && titleMatches(title, name) &&
                by != null && artistMatches(artist, by) &&
                (
                    durationSec == null || row.trackTimeMillis == null ||
                        abs(durationSec - row.trackTimeMillis / 1000.0) <= MAX_DURATION_DIFF_SEC
                )
        }?.previewUrl

/**
 * Klip video musik resmi dari Apple Music sebagai sampul bergerak PER LAGU (diputar bisu dan berulang oleh pemutar
 * sampul bergerak yang sama dengan Canvas Spotify). Ini cuplikan resmi iTunes, bukan video penuh, dan tidak semua lagu
 * punya video musik. Katalog iTunes publik, tanpa akun. Galat jaringan dilempar sebagai [CanvasFetchException] supaya
 * "tidak ada" tidak di-memo; lagu tanpa klip = null.
 */
class AppleMusicVideoCoverSource(
    private val api: ItunesApi,
    private val storefronts: List<String> = listOf("us", "id"),
) : TrackCoverSource {
    override suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
        spotifyUrl: String?,
    ): AnimatedCover? {
        val term = "$artist $title".trim()
        if (term.isEmpty()) return null
        var failed = false
        for (country in storefronts) {
            when (val r = api.searchMusicVideoRows(term, country)) {
                is Outcome.Ok ->
                    pickAppleMusicVideo(r.value, title, artist, durationSec)?.let { return AnimatedCover(it, "apple-video") }
                is Outcome.Err -> {
                    if (r.error is MvError.Cancelled) throw CancellationException("dibatalkan")
                    failed = true
                }
            }
        }
        // Semua storefront gagal = gangguan sementara (jangan di-memo sebagai "tidak ada").
        if (failed && storefronts.isNotEmpty()) throw CanvasFetchException("apple_video_http")
        return null
    }
}
