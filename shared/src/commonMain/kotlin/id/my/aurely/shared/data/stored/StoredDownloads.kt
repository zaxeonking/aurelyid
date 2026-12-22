package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.isJsonTrue
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.text
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.isValidAudioFileName
import id.my.aurely.shared.domain.download.isValidCoverFileName
import id.my.aurely.shared.domain.download.isValidDownloadKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * PEMBACA data unduhan legacy: indeks `aurely:downloads:v1` (`{version, items}`) dan salinan metadata per lagu
 * `download/meta/<kunci>.json` (`native/offline.ts`). Hanya membaca nilai JSON yang sudah diparse; kunci dan berkas
 * = Fase 10, rekonsiliasi dengan isi folder (`initOffline`) dan penulis = Fase 16 (M2).
 */

/** Angka JSON hingga -> Long (pecahan dipotong ke nol, di luar jangkauan Long jenuh: D2/D16); selain itu 0. */
private fun JsonElement?.finiteLongOrZero(): Long = numberOrNull()?.takeIf { it.isFinite() }?.toLong() ?: 0L

/**
 * Padanan `parseItem`. Wajib: objek, `fileName` berkas audio polos, `key` lolos [isValidDownloadKey]; selain itu null.
 * Field teks bertipe salah -> kosong; `coverFileName` tak valid -> null; `bytes`/`savedAt` bukan angka hingga -> 0
 * (nilai negatif DIPERTAHANKAN, seperti legacy); `tagged` hanya JSON `true` sungguhan.
 */
fun parseDownload(raw: JsonElement): Download? {
    val obj = raw.asObjectOrNull() ?: return null
    val key = obj["key"].text()
    val fileName = obj["fileName"].text()
    if (!isValidAudioFileName(fileName) || !isValidDownloadKey(key)) return null
    return Download(
        key = key,
        track =
            Track(
                id = TrackId(key),
                title = obj["title"].text(),
                artistText = obj["artists"].text(),
                album = obj["album"].text(),
                durationSeconds = parseDurationSeconds(obj["duration"].text()),
                coverUrl = obj["cover"].text().ifBlank { null },
                externalUrl = obj["url"].text().ifEmpty { null },
                isrc = null,
            ),
        fileName = fileName,
        coverFileName = obj["coverFileName"].text().takeIf { isValidCoverFileName(it) },
        bytes = obj["bytes"].finiteLongOrZero(),
        savedAt = obj["savedAt"].finiteLongOrZero(),
        tagged = obj["tagged"].isJsonTrue(),
    )
}

/**
 * Padanan `readMeta`: salinan metadata satu lagu dipakai hanya bila lolos [parseDownload] DAN kuncinya sama dengan
 * yang diminta (nama berkas meta = kunci). Selain itu null.
 */
fun parseDownloadMeta(
    raw: JsonElement,
    key: String,
): Download? = parseDownload(raw)?.takeIf { it.key == key }

/**
 * Padanan `loadIndex`: pembungkus bukan objek atau `items` bukan array -> kosong + Recovered; entri rusak dibuang
 * (Recovered). Beda dari Koleksi/Riwayat, legacy TIDAK memeriksa `version` dan TIDAK membuang kunci ganda, jadi
 * di sini juga tidak (kunci ganda dipertahankan, urutan tetap; `findDownload` memakai yang pertama).
 */
fun readDownloads(value: JsonElement): StoredRead<Download> {
    val entries =
        value.asObjectOrNull()?.get("items") as? JsonArray
            ?: return StoredRead(emptyList(), StorageHealth.Recovered)
    val parsed = entries.mapNotNull { parseDownload(it) }
    val health = if (parsed.size == entries.size) StorageHealth.Ok else StorageHealth.Recovered
    return StoredRead(parsed, health)
}
