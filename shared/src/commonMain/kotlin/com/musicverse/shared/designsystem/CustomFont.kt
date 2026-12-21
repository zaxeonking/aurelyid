package com.musicverse.shared.designsystem

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.KeyValueStore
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

/** Kunci baru (fitur baru, bukan dari legacy). Nilai = JSON [customFontText]; kunci hilang = font bawaan aplikasi. */
const val CUSTOM_FONT_KEY: String = "mv2:custom-font:v1"

/** Batas ukuran berkas font pilihan pengguna (sama dengan batas yang dipakai Metrolist: 20 MB). */
const val CUSTOM_FONT_MAX_BYTES: Int = 20 * 1024 * 1024

/**
 * Font kustom yang sedang dipakai. [file] = nama berkas SALINAN di penyimpanan privat aplikasi (bukan jalur asal),
 * [weights] = bobot yang didaftarkan ke Compose (lihat [SfntInfo.weights]), [variable] = berkas font variabel.
 */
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

/** null bila kosong/rusak, nama berkas tidak aman (cegah `../`), atau bobot tidak ada. Data rusak = font bawaan. */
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

/**
 * Nama berkas salinan dari ISI berkas (FNV-1a 32 bit): font yang sama = nama yang sama, font baru = nama baru
 * sehingga Compose tidak memakai berkas lama dari cache saat diganti.
 */
fun customFontFileName(
    bytes: ByteArray,
    cff: Boolean,
): String {
    var h = -0x7ee3623b // 0x811C9DC5
    for (b in bytes) h = (h xor (b.toInt() and 0xFF)) * 16777619
    return "custom-" + h.toUInt().toString(16).padStart(8, '0') + if (cff) ".otf" else ".ttf"
}

/** Nama dari berkas bila font tak punya nama: `Inter_Regular.ttf` -> `Inter Regular`. */
fun familyFromFileName(displayName: String?): String {
    val stem = displayName.orEmpty().substringBeforeLast('.', displayName.orEmpty()).replace('_', ' ').replace('-', ' ').trim()
    return stem.ifEmpty { "Custom font" }
}

/** Hasil menulis salinan font. [Unloadable] = tertulis tetapi mesin teks menolak memuatnya (berkas sudah dibuang). */
enum class FontWriteResult { Ok, Failed, Unloadable }

/** Port penyimpanan berkas salinan (Android: `filesDir/fonts/custom`). */
interface CustomFontFiles {
    /** Tulis atomik (sementara, diperiksa bisa dimuat, lalu ganti nama). Hasil gagal tidak meninggalkan berkas. */
    suspend fun write(
        name: String,
        bytes: ByteArray,
    ): FontWriteResult

    suspend fun delete(name: String)

    /** Hapus semua berkas kecuali [keep] (sisa impor yang terputus). */
    suspend fun deleteAllExcept(keep: String?)
}

sealed interface FontImportResult {
    class Ok(val choice: CustomFontChoice) : FontImportResult

    /** Bukan font yang bisa dipakai ([problem] menjelaskan sebabnya). */
    class Invalid(val problem: SfntProblem) : FontImportResult

    data object TooLarge : FontImportResult

    /** Berkas tidak terbaca (izin dicabut, penyedia berkas gagal). */
    data object Unreadable : FontImportResult

    /** Lolos pemeriksaan tajuk, tetapi mesin teks perangkat menolak memuatnya. */
    data object Unloadable : FontImportResult

    /** Salinan atau pencatatan pilihan gagal; pilihan lama tetap utuh. */
    data object StorageFailed : FontImportResult
}

/**
 * Mengatur font kustom: muat pilihan, impor berkas baru, reset. Urutan impor sengaja aman: periksa -> tulis salinan ->
 * catat pilihan -> baru hapus salinan lama. Kegagalan di langkah mana pun meninggalkan pilihan lama utuh.
 */
class CustomFontManager(
    private val store: KeyValueStore,
    private val files: CustomFontFiles,
) {
    private val state = MutableStateFlow<CustomFontChoice?>(null)

    /** Pilihan sekarang; null = font bawaan aplikasi. */
    val choice: StateFlow<CustomFontChoice?> get() = state

    suspend fun restore() {
        val saved = readCustomFont(store.get(CUSTOM_FONT_KEY))
        state.value = saved
        files.deleteAllExcept(saved?.file)
    }

    /** [bytes] = isi berkas (pemanggil membaca paling banyak [CUSTOM_FONT_MAX_BYTES] + 1), [displayName] = nama berkas asal. */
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

    /** Kembali ke font bawaan dan hapus salinan. Gagal menulis = pilihan tetap (mengembalikan false). */
    suspend fun reset(): Boolean {
        val previous = state.value ?: return true
        if (store.remove(CUSTOM_FONT_KEY) !is Outcome.Ok) return false
        state.value = null
        files.delete(previous.file)
        return true
    }
}
