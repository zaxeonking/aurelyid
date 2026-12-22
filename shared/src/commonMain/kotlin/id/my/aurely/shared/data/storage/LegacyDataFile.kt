package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.data.dto.timestamp
import kotlinx.serialization.json.JsonNull

data class LegacyExport(
    val savedAtMs: Long,
    val items: Map<String, String>,
    val droppedNonString: Int,
)

object LegacyFileError {
    const val NOT_JSON = "legacy_file_not_json"
    const val NOT_OBJECT = "legacy_file_not_object"
    const val UNSUPPORTED_VERSION = "legacy_file_version"
    const val NO_ITEMS = "legacy_file_no_items"
}

fun parseLegacyDataFile(text: String): Outcome<LegacyExport, MvError.BadResponse> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val element =
        when (val parsed = parseJsonText(text, LegacyFileError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    val obj = element.asObjectOrNull() ?: return bad(LegacyFileError.NOT_OBJECT)

    val version = obj["version"]
    if (version != null && version !is JsonNull && version.numberOrNull() != 1.0) {
        return bad(LegacyFileError.UNSUPPORTED_VERSION)
    }

    val rawItems = obj["items"].asObjectOrNull() ?: return bad(LegacyFileError.NO_ITEMS)
    val items = LinkedHashMap<String, String>(rawItems.size)
    var dropped = 0
    for ((key, value) in rawItems) {
        val content = value.stringOrNull()
        if (content == null) dropped++ else items[key] = content
    }
    return Outcome.Ok(LegacyExport(obj["savedAt"].timestamp(), items, dropped))
}
