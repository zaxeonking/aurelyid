package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.flatMap
import com.musicverse.shared.data.dto.parseProviderList
import com.musicverse.shared.data.dto.parseProviderObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Host publik berdokumen (kelas A, D9-4 a): konstanta di kode, bukan konfigurasi build. */
internal const val DEEZER_BASE_URL = "https://api.deezer.com"
internal const val ITUNES_BASE_URL = "https://itunes.apple.com"

/** Legacy `getJson` (`artistApi.ts`): `timeoutMs: 10_000` untuk Deezer dan iTunes. */
internal const val PROVIDER_TIMEOUT_MS = 10_000L

private val PROVIDER_JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Padanan `getList` di `artistApi.ts`: GET lalu ambil daftar pada kunci [key] (`data` Deezer, `results` iTunes).
 * Galat: jaringan/waktu habis/HTTP bukan 2xx dari [ApiHttp] (N1); badan bukan JSON, `null`, atau berisi `error`
 * yang "truthy" = `BadResponse` (`parseProviderList`). Isi [key] yang bukan array = daftar kosong, bukan galat.
 */
internal suspend fun ApiHttp.getProviderList(
    url: String,
    key: String,
    timeoutMs: Long = PROVIDER_TIMEOUT_MS,
): AppResult<List<JsonElement>> =
    getText(url, timeoutMs, PROVIDER_JSON_HEADERS).flatMap { body -> parseProviderList(body, key) }

/**
 * Padanan `getJson` untuk endpoint yang membalas OBJEK (bukan daftar `data`): galat sama dengan [getProviderList];
 * badan non-objek = objek kosong ([parseProviderObject]).
 */
internal suspend fun ApiHttp.getProviderObject(
    url: String,
    timeoutMs: Long = PROVIDER_TIMEOUT_MS,
): AppResult<JsonObject> = getText(url, timeoutMs, PROVIDER_JSON_HEADERS).flatMap { body -> parseProviderObject(body) }
