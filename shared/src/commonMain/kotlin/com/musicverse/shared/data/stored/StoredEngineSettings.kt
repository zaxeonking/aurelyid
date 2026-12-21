package com.musicverse.shared.data.stored

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.parseJsonText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Kunci legacy `engineSettings.ts`: teks JSON `{direct, autoResume}`; diimpor apa adanya sebagai pengaturan mentah. */
const val ENGINE_SETTINGS_KEY: String = "musicverse:engine:v1"

/**
 * Padanan `getAutoResume()` legacy: "Putar otomatis setelah gangguan", bawaan MENYALA. Hanya JSON `false` (bukan
 * string "false", angka 0, atau null) yang mematikan (`autoResume !== false`). Teks kosong, rusak, atau bukan objek
 * = bawaan. Pengaturan bertipe + antarmuka = Fase 19 (PAR-SET-02).
 */
fun readAutoResume(raw: String?): Boolean {
    if (raw == null) return true
    val parsed = (parseJsonText(raw) as? Outcome.Ok)?.value ?: return true
    val value = parsed.asObjectOrNull()?.get("autoResume") as? JsonPrimitive ?: return true
    return value.isString || value.content != "false"
}

/**
 * Padanan `setAutoResume()` legacy: `settings = { ...settings, autoResume }`. Bidang lain di objek lama (mis. `direct`)
 * dipertahankan; teks kosong/rusak/bukan objek dimulai dari bawaan legacy `{direct:false}`.
 */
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
