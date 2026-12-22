package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private val JSON_NUMBER = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")

internal fun parseJsonText(
    text: String,
    notJsonCode: String = ProviderParseError.NOT_JSON,
): Outcome<JsonElement, MvError.BadResponse> {
    val notJson = Outcome.Err(MvError.BadResponse(notJsonCode))
    val element =
        try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            return notJson
        }
    if (element is JsonPrimitive && element !is JsonNull) {
        val raw = text.trimJs()
        val valid = raw.startsWith('"') || raw == "true" || raw == "false" || JSON_NUMBER.matches(raw)
        if (!valid) return notJson
    }
    return Outcome.Ok(element)
}
