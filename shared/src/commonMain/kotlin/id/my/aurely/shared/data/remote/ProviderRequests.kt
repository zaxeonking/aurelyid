package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.flatMap
import id.my.aurely.shared.data.dto.parseProviderList
import id.my.aurely.shared.data.dto.parseProviderObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal const val DEEZER_BASE_URL = "https://api.deezer.com"
internal const val ITUNES_BASE_URL = "https://itunes.apple.com"

internal const val PROVIDER_TIMEOUT_MS = 10_000L

private val PROVIDER_JSON_HEADERS = mapOf("Accept" to "application/json")

internal suspend fun ApiHttp.getProviderList(
    url: String,
    key: String,
    timeoutMs: Long = PROVIDER_TIMEOUT_MS,
): AppResult<List<JsonElement>> =
    getText(url, timeoutMs, PROVIDER_JSON_HEADERS).flatMap { body -> parseProviderList(body, key) }

internal suspend fun ApiHttp.getProviderObject(
    url: String,
    timeoutMs: Long = PROVIDER_TIMEOUT_MS,
): AppResult<JsonObject> = getText(url, timeoutMs, PROVIDER_JSON_HEADERS).flatMap { body -> parseProviderObject(body) }
