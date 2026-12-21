package com.musicverse.shared.domain.download.transfer

import com.musicverse.shared.domain.player.proxy.HttpUrlConnectionUpstream
import com.musicverse.shared.domain.player.proxy.UpstreamPort

private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
private const val DOWNLOAD_READ_TIMEOUT_MS = 20_000

/**
 * [UpstreamPort] unduhan di atas `HttpURLConnection` (`NativeDownloader.open` **[K]**): sambung 10 dtk, baca 20 dtk,
 * `Accept-Encoding: identity`. [userAgent] dari sumber (kosong = bawaan sistem). URL harus sudah lolos pemeriksaan
 * `http(s)` oleh penelepon.
 */
fun downloadUpstream(
    url: String,
    userAgent: String,
): UpstreamPort =
    HttpUrlConnectionUpstream(
        url = url,
        userAgent = userAgent,
        connectTimeoutMs = DOWNLOAD_CONNECT_TIMEOUT_MS,
        readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
        identityEncoding = true,
    )
