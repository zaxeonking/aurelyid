package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Kunci daftar pada respons Deezer (`data`) dan iTunes (`results`). */
object ProviderListKey {
    const val DEEZER = "data"
    const val ITUNES = "results"
}

/** Kode galat stabil untuk [MvError.BadResponse.detail] pada respons Deezer/iTunes (tanpa pesan server, M3). */
object ProviderParseError {
    const val NOT_JSON = "not_json"
    const val NULL_BODY = "null_body"

    /** Deezer membalas galat (mis. kuota habis) dengan HTTP 200 dan `{ "error": ... }`. */
    const val PROVIDER_ERROR = "provider_error"
}

/**
 * Padanan `getJson` + `getList` di `artistApi.ts`.
 *
 * - `error` "truthy" (objek/array apa pun termasuk kosong, string tak kosong, `true`, angka != 0) -> galat
 *   [ProviderParseError.PROVIDER_ERROR]; `error` 0/""/false/null tidak dihitung galat.
 * - Isi `[key]` bukan array (atau tak ada) -> daftar kosong; tubuh array/string/angka -> daftar kosong.
 * - Tubuh JSON `null` -> [ProviderParseError.NULL_BODY] (legacy: TypeError); bukan JSON -> `not_json`.
 */
fun parseProviderList(
    body: JsonElement,
    key: String,
): Outcome<List<JsonElement>, MvError.BadResponse> {
    if (body is JsonNull) return Outcome.Err(MvError.BadResponse(ProviderParseError.NULL_BODY))
    val obj = body as? JsonObject ?: return Outcome.Ok(emptyList())
    if (obj["error"].isJsTruthy()) return Outcome.Err(MvError.BadResponse(ProviderParseError.PROVIDER_ERROR))
    val list = obj[key] as? JsonArray ?: return Outcome.Ok(emptyList())
    return Outcome.Ok(list.toList())
}

fun parseProviderList(
    body: String,
    key: String,
): Outcome<List<JsonElement>, MvError.BadResponse> {
    val element =
        when (val parsed = parseJsonText(body, ProviderParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseProviderList(element, key)
}

/**
 * Padanan `getJson` untuk respons BERBENTUK OBJEK (`/playlist/{id}`, `/album/{id}`, `/track/{id}`): `error`
 * "truthy" -> [ProviderParseError.PROVIDER_ERROR]; JSON `null` -> `null_body`. Badan yang bukan objek (array, string,
 * angka, boolean) menjadi objek kosong: di legacy `body.error`/`body.genres`/`body.bpm` pada nilai seperti itu
 * hanya `undefined`, bukan galat.
 */
fun parseProviderObject(body: JsonElement): Outcome<JsonObject, MvError.BadResponse> {
    if (body is JsonNull) return Outcome.Err(MvError.BadResponse(ProviderParseError.NULL_BODY))
    val obj = body as? JsonObject ?: return Outcome.Ok(JsonObject(emptyMap()))
    if (obj["error"].isJsTruthy()) return Outcome.Err(MvError.BadResponse(ProviderParseError.PROVIDER_ERROR))
    return Outcome.Ok(obj)
}

fun parseProviderObject(body: String): Outcome<JsonObject, MvError.BadResponse> {
    val element =
        when (val parsed = parseJsonText(body, ProviderParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseProviderObject(element)
}
