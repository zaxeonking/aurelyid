package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private val JSON_NUMBER = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")

/**
 * Padanan `JSON.parse` legacy: badan bukan JSON = `BadResponse(notJsonCode)`. JSON `null` tetap sah ([JsonNull]).
 *
 * `Json.parseToJsonElement` menerima literal TANPA TANDA KUTIP di tingkat atas (`<html>`, `oops`, `12abc` menjadi
 * `JsonLiteral`), padahal `JSON.parse` melempar; halaman galat HTML dari proxy/CDN akan lolos sebagai "JSON" dan
 * baru gagal jauh di hilir. Karena itu literal tingkat atas diperiksa ulang: hanya string bertanda kutip,
 * `true`/`false`, dan angka JSON yang sah yang diterima. SEMUA parser teks JSON di proyek ini wajib lewat sini
 * (jangan panggil `Json.parseToJsonElement` langsung untuk badan respons).
 */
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
