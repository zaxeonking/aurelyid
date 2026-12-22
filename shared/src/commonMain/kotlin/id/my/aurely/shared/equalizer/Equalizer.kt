package id.my.aurely.shared.equalizer

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

const val EQ_KEY: String = "aurely:eq:v1"
const val EQ_PRESETS_KEY: String = "aurely:eq:presets:v1"

const val EQ_BAND_COUNT: Int = 10
const val EQ_RANGE_DB: Int = 12
const val EQ_MAX_USER_PRESETS: Int = 10
const val EQ_MAX_NAME: Int = 20
const val EQ_CUSTOM: String = "Custom"

val EQ_FREQS_HZ: List<Int> = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

val EQ_FLAT: List<Double> = List(EQ_BAND_COUNT) { 0.0 }

data class EqPreset(
    val name: String,
    val gains: List<Double>,
)

data class EqState(
    val enabled: Boolean = false,
    val preset: String = "Flat",
    val gains: List<Double> = EQ_FLAT,
)

private fun p(
    name: String,
    vararg g: Int,
) = EqPreset(name, g.map { it.toDouble() })

val EQ_BUILT_IN: List<EqPreset> =
    listOf(
        p("Flat", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        p("Bass Boost", 6, 5, 4, 2, 0, 0, 0, 0, 0, 0),
        p("Bass Reducer", -6, -5, -4, -2, 0, 0, 0, 0, 0, 0),
        p("Treble Boost", 0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
        p("Vocal", -2, -2, -1, 1, 3, 4, 3, 1, 0, -1),
        p("Pop", -1, 1, 3, 4, 3, 0, -1, -1, 1, 2),
        p("Rock", 4, 3, 2, 0, -1, -1, 1, 3, 4, 4),
        p("Electronic", 5, 4, 1, 0, -2, 2, 1, 2, 4, 5),
        p("Classical", 0, 0, 0, 0, 0, 0, -2, -2, -2, -4),
    )

fun clampGain(v: Double): Double {
    val n = if (v.isFinite()) v else 0.0
    return (floor(n * 2 + 0.5) / 2).coerceIn(-EQ_RANGE_DB.toDouble(), EQ_RANGE_DB.toDouble())
}

private fun parse(raw: String?): kotlinx.serialization.json.JsonElement? =
    if (raw.isNullOrBlank()) null else runCatching { Json.parseToJsonElement(raw) }.getOrNull()

private fun gainsOf(el: kotlinx.serialization.json.JsonElement?): List<Double>? {
    val arr = el as? JsonArray ?: return null
    if (arr.size != EQ_BAND_COUNT) return null
    return arr.map { clampGain(((it as? JsonPrimitive)?.takeIf { x -> !x.isString })?.doubleOrNull ?: 0.0) }
}

private val LEGACY_PRESET_NAMES = mapOf("Vokal" to "Vocal", "Elektronik" to "Electronic", "Klasik" to "Classical")

fun readEq(raw: String?): EqState {
    val obj = parse(raw) as? JsonObject ?: return EqState()
    val enabled = ((obj["enabled"] as? JsonPrimitive)?.takeIf { !it.isString })?.booleanOrNull == true
    val preset = (obj["preset"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { LEGACY_PRESET_NAMES[it] ?: it } ?: EQ_CUSTOM
    return EqState(enabled, preset, gainsOf(obj["gains"]) ?: EQ_FLAT)
}

private fun num(d: Double): String = if (d == floor(d)) d.roundToInt().toString() else d.toString()

fun eqText(state: EqState): String =
    "{\"enabled\":${state.enabled},\"preset\":${JsonPrimitive(state.preset)},\"gains\":[${state.gains.joinToString(",") { num(it) }}]}"

fun cleanPresetName(value: String): String = value.replace(Regex("\\s+"), " ").trim().take(EQ_MAX_NAME)

fun isBuiltinName(name: String): Boolean =
    name.equals(EQ_CUSTOM, ignoreCase = true) || EQ_BUILT_IN.any { it.name.equals(name, ignoreCase = true) }

fun readUserPresets(raw: String?): List<EqPreset> {
    val arr = parse(raw) as? JsonArray ?: return emptyList()
    val out = mutableListOf<EqPreset>()
    for (el in arr) {
        val o = el as? JsonObject ?: continue
        val rawName = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
        val gains = gainsOf(o["gains"]) ?: continue
        val name = cleanPresetName(rawName)
        if (name.isNotEmpty() && !isBuiltinName(name) && out.none { it.name == name }) out += EqPreset(name, gains)
    }
    return out.take(EQ_MAX_USER_PRESETS)
}

fun userPresetsText(presets: List<EqPreset>): String =
    presets.joinToString(prefix = "[", postfix = "]", separator = ",") { p ->
        "{\"name\":${JsonPrimitive(p.name)},\"gains\":[${p.gains.joinToString(",") { num(it) }}]}"
    }

fun matchBuiltinPreset(gains: List<Double>): String = EQ_BUILT_IN.firstOrNull { it.gains == gains }?.name ?: EQ_CUSTOM

sealed interface SaveResult {
    data class Saved(val presets: List<EqPreset>, val name: String) : SaveResult

    data object EmptyName : SaveResult

    data object BuiltInName : SaveResult

    data object Full : SaveResult
}

fun savePreset(
    existing: List<EqPreset>,
    rawName: String,
    gains: List<Double>,
): SaveResult {
    val name = cleanPresetName(rawName)
    if (name.isEmpty()) return SaveResult.EmptyName
    if (isBuiltinName(name)) return SaveResult.BuiltInName
    val idx = existing.indexOfFirst { it.name == name }
    if (idx < 0 && existing.size >= EQ_MAX_USER_PRESETS) return SaveResult.Full
    val entry = EqPreset(name, gains.map { clampGain(it) })
    val next = if (idx >= 0) existing.toMutableList().also { it[idx] = entry } else existing + entry
    return SaveResult.Saved(next, name)
}

fun deviceLevelsMb(
    gains: List<Double>,
    centerHz: List<Int>,
    minMb: Int,
    maxMb: Int,
): List<Int> {
    val g = List(EQ_BAND_COUNT) { clampGain(gains.getOrNull(it) ?: 0.0) }
    val freqs = EQ_FREQS_HZ.map { it.toDouble() }
    return centerHz.map { hzInt ->
        val hz = hzInt.toDouble()
        val db =
            when {
                hz <= freqs.first() -> g.first()
                hz > freqs.last() -> g.last()
                else -> {
                    val i = freqs.indexOfFirst { hz <= it }.coerceAtLeast(1)
                    val t = (ln(hz) - ln(freqs[i - 1])) / (ln(freqs[i]) - ln(freqs[i - 1]))
                    g[i - 1] + (g[i] - g[i - 1]) * t
                }
            }
        floor(db * 100 + 0.5).toInt().coerceIn(minMb, maxMb)
    }
}
