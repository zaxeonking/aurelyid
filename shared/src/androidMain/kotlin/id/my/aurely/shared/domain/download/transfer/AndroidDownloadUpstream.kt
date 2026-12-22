package id.my.aurely.shared.domain.download.transfer

import id.my.aurely.shared.domain.player.proxy.HttpUrlConnectionUpstream
import id.my.aurely.shared.domain.player.proxy.UpstreamPort

private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
private const val DOWNLOAD_READ_TIMEOUT_MS = 20_000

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
