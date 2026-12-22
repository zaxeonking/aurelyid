package id.my.aurely.shared.designsystem

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

const val CUSTOM_FONT_KEY: String = "mv2:custom-font:v1"

const val CUSTOM_FONT_MAX_BYTES: Int = 20 * 1024 * 1024

class CustomFontChoice(
    val file: String,
    val family: String,
    val weights: List<Int>,
    val variable: Boolean,
)

private val FILE_NAME = Regex("^custom-[0-9a-f]{8}\\.(ttf|otf)$")
private val json = Json { ignoreUnknownKeys = true }

fun isSafeCustomFontFileName(name: String): Boolean = FILE_NAME.matches(name)

fun customFontText(choice: CustomFontChoice): String =
    buildJsonObject {
        put("file", choice.file)
        put("family", choice.family)
        put("variable", choice.variable)
        put("weights", buildJsonArray { choice.weights.forEach { add(JsonPrimitive(it)) } })
    }.toString()

fun readCustomFont(raw: String?): CustomFontChoice? {
    if (raw.isNullOrBlank()) return null
    val o = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val file = (o["file"] as? JsonPrimitive)?.contentOrNull ?: return null
    if (!isSafeCustomFontFileName(file)) return null
    val family = (o["family"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
    val weights =
        (o["weights"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            ?.filter { it in 1..1000 }
            ?.distinct()
            ?.sorted()
            .orEmpty()
    if (weights.isEmpty()) return null
    val variable = (o["variable"] as? JsonPrimitive)?.booleanOrNull ?: false
    return CustomFontChoice(file, family, weights, variable)
}

fun customFontFileName(
    bytes: ByteArray,
    cff: Boolean,
): String {
    var h = -0x7ee3623b
    for (b in bytes) h = (h xor (b.toInt() and 0xFF)) * 16777619
    return "custom-" + h.toUInt().toString(16).padStart(8, '0') + if (cff) ".otf" else ".ttf"
}

fun familyFromFileName(displayName: String?): String {
    val stem = displayName.orEmpty().substringBeforeLast('.', displayName.orEmpty()).replace('_', ' ').replace('-', ' ').trim()
    return stem.ifEmpty { "Custom font" }
}

enum class FontWriteResult { Ok, Failed, Unloadable }

interface CustomFontFiles {
    suspend fun write(
        name: String,
        bytes: ByteArray,
    ): FontWriteResult

    suspend fun delete(name: String)

    suspend fun deleteAllExcept(keep: String?)
}

sealed interface FontImportResult {
    class Ok(val choice: CustomFontChoice) : FontImportResult

    class Invalid(val problem: SfntProblem) : FontImportResult

    data object TooLarge : FontImportResult

    data object Unreadable : FontImportResult

    data object Unloadable : FontImportResult

    data object StorageFailed : FontImportResult
}

class CustomFontManager(
    private val store: KeyValueStore,
    private val files: CustomFontFiles,
) {
    private val state = MutableStateFlow<CustomFontChoice?>(null)

    val choice: StateFlow<CustomFontChoice?> get() = state

    suspend fun restore() {
        val saved = readCustomFont(store.get(CUSTOM_FONT_KEY))
        state.value = saved
        files.deleteAllExcept(saved?.file)
    }

    suspend fun importFont(
        bytes: ByteArray,
        displayName: String?,
    ): FontImportResult {
        if (bytes.size > CUSTOM_FONT_MAX_BYTES) return FontImportResult.TooLarge
        val info =
            when (val r = SfntReader.read(bytes)) {
                is SfntResult.Bad -> return FontImportResult.Invalid(r.problem)
                is SfntResult.Ok -> r.info
            }
        val choice =
            CustomFontChoice(
                file = customFontFileName(bytes, info.cff),
                family = info.family ?: familyFromFileName(displayName),
                weights = info.weights,
                variable = info.variable,
            )
        val previous = state.value
        if (previous?.file != choice.file) {
            when (files.write(choice.file, bytes)) {
                FontWriteResult.Ok -> Unit
                FontWriteResult.Failed -> return FontImportResult.StorageFailed
                FontWriteResult.Unloadable -> return FontImportResult.Unloadable
            }
        }
        if (store.set(CUSTOM_FONT_KEY, customFontText(choice)) !is Outcome.Ok) {
            if (previous?.file != choice.file) files.delete(choice.file)
            return FontImportResult.StorageFailed
        }
        state.value = choice
        if (previous != null && previous.file != choice.file) files.delete(previous.file)
        return FontImportResult.Ok(choice)
    }

    suspend fun reset(): Boolean {
        val previous = state.value ?: return true
        if (store.remove(CUSTOM_FONT_KEY) !is Outcome.Ok) return false
        state.value = null
        files.delete(previous.file)
        return true
    }
}
