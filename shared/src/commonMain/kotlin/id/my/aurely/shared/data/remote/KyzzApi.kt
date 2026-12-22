package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.policy.RetryPolicy
import id.my.aurely.shared.core.policy.execute
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.flatMap
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.dto.KyzzAudioDto
import id.my.aurely.shared.data.dto.parseKyzzResponse

private const val KYZZ_PATH = "/api/download/spotify"

internal const val KYZZ_TIMEOUT_MS = 30_000L

internal val KYZZ_RETRY = RetryPolicy(maxRetries = 1, baseDelayMs = 700, maxDelayMs = 700)

private val JSON_HEADERS = mapOf("Accept" to "application/json")

class KyzzApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
) {
    suspend fun trackAudio(trackLink: String): AppResult<KyzzAudioDto> {
        val base = endpoints.kyzzBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$KYZZ_PATH?url=${encodeUriComponent(trackLink)}"
        return KYZZ_RETRY.execute(isRetryable = { it != MvError.Unsupported }) {
            http
                .getText(url, KYZZ_TIMEOUT_MS, JSON_HEADERS)
                .flatMap { body -> parseKyzzResponse(body) }
        }
    }
}
