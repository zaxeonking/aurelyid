package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val ENGINE_SETTINGS_KEY: String = "aurely:engine:v1"

fun readAutoResume(raw: String?): Boolean {
    if (raw == null) return true
    val parsed = (parseJsonText(raw) as? Outcome.Ok)?.value ?: return true
    val value = parsed.asObjectOrNull()?.get("autoResume") as? JsonPrimitive ?: return true
    return value.isString || value.content != "false"
}

fun engineSettingsWithAutoResume(
    raw: String?,
    enabled: Boolean,
): String {
    val existing = raw?.let { (parseJsonText(it) as? Outcome.Ok)?.value.asObjectOrNull() }
    val fields = LinkedHashMap<String, JsonElement>()
    if (existing != null) fields.putAll(existing) else fields["direct"] = JsonPrimitive(false)
    fields["autoResume"] = JsonPrimitive(enabled)
    return JsonObject(fields).toString()
}
