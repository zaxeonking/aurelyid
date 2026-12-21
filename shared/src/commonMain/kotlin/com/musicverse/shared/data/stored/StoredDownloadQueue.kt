package com.musicverse.shared.data.stored

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.isJsonTrue
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.dto.text
import com.musicverse.shared.domain.download.DEFAULT_DOWNLOAD_QUALITY
import com.musicverse.shared.domain.download.DEFAULT_FAILURE_TEXT
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.FailedDownload
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * PEMBACA setelan dan antrean unduhan legacy (`downloads.ts`: `initDownloads`, `asTrack`). Hanya membaca nilai JSON
 * yang sudah diparse; null = kunci kosong, rusak, atau tak terbaca. Data dianggap tidak tepercaya. Penulis dan
 * penyimpanan = 16.3.
 */

/** Kunci legacy setelan unduhan: `{wifiOnly, chargingOnly, exportMusic, downloadQuality, thirdPartyFallback}`. */
const val DOWNLOAD_SETTINGS_KEY: String = "musicverse:download-settings:v1"

/**
 * Padanan pembacaan setelan di `initDownloads`: bukan objek (kosong/rusak/null/angka/string/array) = bawaan.
 * Tiap saklar hanya JSON `true` sungguhan (string "true" dan angka 1 tidak); `downloadQuality` hanya
 * `high`/`normal`/`low` (selain itu bawaan [DEFAULT_DOWNLOAD_QUALITY]).
 */
fun readDownloadSettings(value: JsonElement?): DownloadSettings {
    val obj = value.asObjectOrNull() ?: return DownloadSettings()
    return DownloadSettings(
        wifiOnly = obj["wifiOnly"].isJsonTrue(),
        chargingOnly = obj["chargingOnly"].isJsonTrue(),
        exportMusic = obj["exportMusic"].isJsonTrue(),
        quality = DownloadQuality.fromStoredName(obj["downloadQuality"].stringOrNull()) ?: DEFAULT_DOWNLOAD_QUALITY,
        thirdPartyFallback = obj["thirdPartyFallback"].isJsonTrue(),
    )
}

/**
 * Padanan `asTrack`: objek dengan `title` tidak kosong (setelah `trim`) wajib; field teks bertipe salah = kosong;
 * durasi dari teks `m:dd`; sampul/url kosong = null. BEDA dari legacy (disengaja): `id` kosong diganti
 * `restored-<kunci unduhan>` yang tetap, bukan acak, supaya pemulihan bisa diuji dan hasilnya sama tiap kali.
 */
internal fun parseQueuedTrack(raw: JsonElement?): Track? {
    val obj = raw.asObjectOrNull() ?: return null
    val title = obj["title"].text()
    if (title.trimJs().isEmpty()) return null
    val artists = obj["artists"].text()
    val url = obj["url"].text()
    val id = obj["id"].text().ifEmpty { "restored-" + downloadKeyOf(title, artists, url) }
    return Track(
        id = TrackId(id),
        title = title,
        artistText = artists,
        album = obj["album"].text(),
        durationSeconds = parseDurationSeconds(obj["duration"].text()),
        coverUrl = obj["cover"].text().ifEmpty { null },
        externalUrl = url.ifEmpty { null },
        isrc = null,
    )
}

/**
 * Padanan pembacaan `musicverse:download-queue:v1` (`{version, queue, failed}`): bukan objek = kosong; `version`
 * TIDAK diperiksa (legacy tidak); `queue`/`failed` yang bukan array = kosong; entri rusak dibuang; `message` bukan
 * string = [DEFAULT_FAILURE_TEXT]. Pembuangan duplikat dan yang sudah diunduh = `restoreDownloadQueue`.
 */
fun readDownloadQueue(value: JsonElement?): SavedDownloadQueue {
    val obj = value.asObjectOrNull() ?: return SavedDownloadQueue(emptyList(), emptyList())
    val queue = (obj["queue"] as? JsonArray)?.mapNotNull { parseQueuedTrack(it) }.orEmpty()
    val failed =
        (obj["failed"] as? JsonArray)
            ?.mapNotNull { entry ->
                val item = entry.asObjectOrNull() ?: return@mapNotNull null
                val track = parseQueuedTrack(item["track"]) ?: return@mapNotNull null
                FailedDownload(track, item["message"].stringOrNull() ?: DEFAULT_FAILURE_TEXT)
            }.orEmpty()
    return SavedDownloadQueue(queue, failed)
}
