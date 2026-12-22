package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

object ProviderListKey {
    const val DEEZER = "data"
    const val ITUNES = "results"
}

object ProviderParseError {
    const val NOT_JSON = "not_json"
    const val NULL_BODY = "null_body"

    const val PROVIDER_ERROR = "provider_error"
}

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
