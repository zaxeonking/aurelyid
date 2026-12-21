package com.musicverse.shared.data.stored

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.parseJsonText
import kotlinx.serialization.json.JsonPrimitive

/** Kunci legacy `smartShuffle.ts`: teks JSON `{on}`. */
const val SMART_SHUFFLE_KEY: String = "musicverse:smart-shuffle:v1"

/** Kunci legacy `radio.ts`: teks JSON `{auto}`. */
const val RADIO_SETTINGS_KEY: String = "musicverse:radio:v1"

private fun boolField(
    raw: String?,
    field: String,
): JsonPrimitive? {
    if (raw == null) return null
    val parsed = (parseJsonText(raw) as? Outcome.Ok)?.value ?: return null
    return parsed.asObjectOrNull()?.get(field) as? JsonPrimitive
}

/** Bawaan MENYALA (diubah dari legacy): data kosong/rusak = nyala; hanya JSON `false` sungguhan yang mematikan. */
fun readSmartShuffle(raw: String?): Boolean {
    val value = boolField(raw, "on") ?: return true
    return value.isString || value.content != "false"
}

/** Padanan `loadAuto()` radio: bawaan MENYALA; hanya JSON `false` yang mematikan (`auto !== false`). */
fun readRadioAuto(raw: String?): Boolean {
    val value = boolField(raw, "auto") ?: return true
    return value.isString || value.content != "false"
}

/** Padanan `setRadioAuto()` legacy: `writeJson(KEY, { auto })`. */
fun radioAutoText(enabled: Boolean): String = "{\"auto\":$enabled}"

/** Padanan `setSmartShuffle()` legacy: teks JSON `{on}`. */
fun smartShuffleText(on: Boolean): String = "{\"on\":$on}"
