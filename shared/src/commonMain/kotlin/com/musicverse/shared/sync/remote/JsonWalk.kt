package com.musicverse.shared.sync.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal fun parseJsonOrNull(text: String): JsonElement? =
    try {
        Json.parseToJsonElement(text)
    } catch (e: Exception) {
        null
    }

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject

internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray

internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull

/** Telusuri jalur: String = kunci objek, Int = indeks larik. Null bila ada yang tidak cocok. */
internal fun JsonElement?.at(vararg path: Any): JsonElement? {
    var cur: JsonElement? = this
    for (step in path) {
        cur =
            when (step) {
                is String -> (cur as? JsonObject)?.get(step)
                is Int -> (cur as? JsonArray)?.getOrNull(step)
                else -> null
            }
        if (cur == null) return null
    }
    return cur
}

/** Semua nilai bernama [key] di seluruh pohon (urutan dokumen). Dipakai untuk respons `youtubei` yang bersarang dalam. */
internal fun JsonElement.collect(
    key: String,
    out: MutableList<JsonElement> = ArrayList(),
): MutableList<JsonElement> {
    when (this) {
        is JsonObject ->
            for ((k, v) in this) {
                if (k == key) out.add(v)
                v.collect(key, out)
            }
        is JsonArray -> for (v in this) v.collect(key, out)
        else -> Unit
    }
    return out
}

internal fun JsonElement.firstValue(key: String): JsonElement? = collect(key).firstOrNull()
