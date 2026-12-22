package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import kotlinx.serialization.json.JsonPrimitive

const val SMART_SHUFFLE_KEY: String = "aurely:smart-shuffle:v1"

const val RADIO_SETTINGS_KEY: String = "aurely:radio:v1"

private fun boolField(
    raw: String?,
    field: String,
): JsonPrimitive? {
    if (raw == null) return null
    val parsed = (parseJsonText(raw) as? Outcome.Ok)?.value ?: return null
    return parsed.asObjectOrNull()?.get(field) as? JsonPrimitive
}

fun readSmartShuffle(raw: String?): Boolean {
    val value = boolField(raw, "on") ?: return true
    return value.isString || value.content != "false"
}

fun readRadioAuto(raw: String?): Boolean {
    val value = boolField(raw, "auto") ?: return true
    return value.isString || value.content != "false"
}

fun radioAutoText(enabled: Boolean): String = "{\"auto\":$enabled}"

fun smartShuffleText(on: Boolean): String = "{\"on\":$on}"
