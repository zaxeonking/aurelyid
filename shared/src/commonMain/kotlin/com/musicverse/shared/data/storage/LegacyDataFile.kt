package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.dto.timestamp
import kotlinx.serialization.json.JsonNull

/**
 * Isi berkas cermin aplikasi lama: `Android/data/<paket>/files/data/musicverse-data.json`,
 * `{ version: 1, savedAt, items: { kunci: nilaiTeks } }` (`native/nativeStorage.ts`, `01-current-state.md` §6.1).
 * Ini satu-satunya sumber impor yang praktis: `localStorage` WebView tidak terbaca dari aplikasi Kotlin.
 *
 * @property savedAtMs `savedAt` bila berupa angka (ms); 0 bila hilang atau bukan angka (bentuk persisnya belum
 *   diperiksa **[?]**, tidak dipakai untuk keputusan).
 * @property droppedNonString jumlah entri `items` yang nilainya bukan string (dibuang).
 */
data class LegacyExport(
    val savedAtMs: Long,
    val items: Map<String, String>,
    val droppedNonString: Int,
)

/** Kode galat stabil untuk [MvError.BadResponse.detail]. */
object LegacyFileError {
    const val NOT_JSON = "legacy_file_not_json"
    const val NOT_OBJECT = "legacy_file_not_object"
    const val UNSUPPORTED_VERSION = "legacy_file_version"
    const val NO_ITEMS = "legacy_file_no_items"
}

/**
 * Membaca teks berkas cermin. Toleran seperti legacy: `version` hilang atau `null` diterima; angka selain 1 ditolak
 * (format dari masa depan tidak boleh ditebak). Nilai `items` yang bukan string dibuang dan dihitung. Berkas rusak
 * TIDAK melempar: hasilnya galat dan pemanggil memutuskan (pengguna baru vs berkas rusak).
 */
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
