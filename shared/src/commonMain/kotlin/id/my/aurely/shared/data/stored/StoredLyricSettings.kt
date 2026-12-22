package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.domain.lyrics.LyricOffset
import id.my.aurely.shared.domain.lyrics.LyricOrigin
import id.my.aurely.shared.domain.lyrics.LyricPriority
import id.my.aurely.shared.domain.lyrics.LyricProviderPrefs
import id.my.aurely.shared.domain.lyrics.LyricSourceId
import id.my.aurely.shared.domain.lyrics.LyricSourceOrder
import id.my.aurely.shared.domain.lyrics.WordProviderId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.floor

object LyricSettingKeys {
    const val PROVIDERS = "aurely:lyricProviders"
    const val PINS = "mv:lyricSource:v1"
    const val MAX_PINS = 500
}

private fun parseOrNull(raw: String?): JsonElement? {
    if (raw == null) return null
    return (parseJsonText(raw) as? Outcome.Ok)?.value
}

fun parseLyricProviderPrefs(
    raw: String?,
    bestMatchDefault: Boolean = false,
): LyricProviderPrefs {
    val obj = parseOrNull(raw).asObjectOrNull() ?: return LyricProviderPrefs(bestMatch = bestMatchDefault)
    val order = providerIds(obj["order"]).toMutableList()
    for (provider in WordProviderId.entries) if (provider !in order) order += provider
    val finalOrder = order.distinct()
    val sync = obj["wordSync"] as? JsonPrimitive
    val wordSync = if (sync != null && sync !is JsonNull && !sync.isString) sync.booleanOrNull ?: true else true
    val sourceOrder =
        if (obj["sourceOrder"] is JsonArray) {
            LyricSourceOrder.normalize(originIds(obj["sourceOrder"]))
        } else {
            LyricSourceOrder.fromLegacy(finalOrder)
        }
    return LyricProviderPrefs(
        priority = LyricPriority.fromId(obj["priority"].stringOrNull()) ?: LyricProviderPrefs().priority,
        wordSync = wordSync,
        order = finalOrder,
        disabled = providerIds(obj["disabled"]).distinct(),
        bestMatch = boolOr(obj["bestMatch"], bestMatchDefault),
        wordFirst = boolOr(obj["wordFirst"], true),
        sourceOrder = sourceOrder,
        legacyDisabled = originIds(obj["legacyDisabled"]).filter { !LyricSourceOrder.isWordProvider(it) }.distinct(),
    )
}

private fun boolOr(
    element: JsonElement?,
    default: Boolean,
): Boolean {
    val primitive = element as? JsonPrimitive ?: return default
    if (primitive is JsonNull || primitive.isString) return default
    return primitive.booleanOrNull ?: default
}

private fun originIds(element: JsonElement?): List<LyricOrigin> =
    (element as? JsonArray)?.mapNotNull { LyricSourceOrder.fromId(it.stringOrNull()) } ?: emptyList()

private fun providerIds(element: JsonElement?): List<WordProviderId> =
    (element as? JsonArray)?.mapNotNull { WordProviderId.fromId(it.stringOrNull()) } ?: emptyList()

fun encodeLyricProviderPrefs(prefs: LyricProviderPrefs): String =
    buildJsonObject {
        put("priority", prefs.priority.id)
        put("wordSync", prefs.wordSync)
        put("order", JsonArray(prefs.order.map { JsonPrimitive(it.id) }))
        put("disabled", JsonArray(prefs.disabled.map { JsonPrimitive(it.id) }))
        put("bestMatch", prefs.bestMatch)
        put("wordFirst", prefs.wordFirst)
        put("sourceOrder", JsonArray(prefs.sourceOrder.map { JsonPrimitive(LyricSourceOrder.idOf(it)) }))
        put("legacyDisabled", JsonArray(prefs.legacyDisabled.map { JsonPrimitive(LyricSourceOrder.idOf(it)) }))
    }.toString()

data class LyricPin(
    val source: LyricSourceId,
    val at: Double,
)

fun parseLyricPins(raw: String?): LinkedHashMap<String, LyricPin> {
    val out = LinkedHashMap<String, LyricPin>()
    val obj = parseOrNull(raw) as? JsonObject ?: return out
    for ((key, entry) in obj) {
        val e = entry.asObjectOrNull() ?: continue
        val source = LyricSourceId.fromId(e["source"].stringOrNull()) ?: continue
        out[key] = LyricPin(source, e["at"].numberOrNull() ?: 0.0)
    }
    return out
}

fun withLyricPin(
    pins: LinkedHashMap<String, LyricPin>,
    key: String,
    source: LyricSourceId?,
    nowMs: Long,
): LinkedHashMap<String, LyricPin> {
    val map = LinkedHashMap(pins)
    if (source == null) map.remove(key) else map[key] = LyricPin(source, nowMs.toDouble())
    if (map.size > LyricSettingKeys.MAX_PINS) {
        val oldest = map.keys.sortedBy { map.getValue(it).at }.take(map.size - LyricSettingKeys.MAX_PINS)
        for (k in oldest) map.remove(k)
    }
    return map
}

fun encodeLyricPins(pins: Map<String, LyricPin>): String =
    JsonObject(
        pins.mapValues { (_, pin) ->
            buildJsonObject {
                put("source", pin.source.id)
                put("at", jsonNumber(pin.at))
            }
        },
    ).toString()

private fun jsonNumber(value: Double): JsonPrimitive =
    if (value == floor(value) && abs(value) < 1e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)

fun parseLyricOffset(raw: String?): Double {
    val n = parseOrNull(raw).numberOrNull() ?: return 0.0
    return if (n.isFinite()) LyricOffset.clamp(n) else 0.0
}
