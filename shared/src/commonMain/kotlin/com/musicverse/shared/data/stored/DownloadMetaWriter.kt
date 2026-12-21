package com.musicverse.shared.data.stored

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.track.formatDuration
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Penulis M2: [Download] -> JSON `DownloadedTrack` legacy untuk jurnal `download/meta/<kunci>.json`
 * (`JSON.stringify(item)`
 * di `writeMeta`). Bentuk dan urutan field sama dengan legacy supaya aplikasi lama (dan [parseDownloadMeta]) bisa
 * membacanya: `key, title, artists, album, duration, url, cover, fileName, [coverFileName], bytes, savedAt, [tagged]`.
 * `duration` = teks `m:dd` (0 detik/null -> `0:00`, seperti `formatTime(0)`); `url`/`cover` null -> teks kosong;
 * `coverFileName` hanya bila ada; `tagged` hanya bila true.
 */
fun buildDownloadMetaJson(download: Download): String {
    val track = download.track
    val fields = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
    fields["key"] = JsonPrimitive(download.key)
    fields["title"] = JsonPrimitive(track.title)
    fields["artists"] = JsonPrimitive(track.artistText)
    fields["album"] = JsonPrimitive(track.album)
    fields["duration"] = JsonPrimitive(formatDuration(track.durationSeconds?.toDouble()))
    fields["url"] = JsonPrimitive(track.externalUrl.orEmpty())
    fields["cover"] = JsonPrimitive(track.coverUrl.orEmpty())
    fields["fileName"] = JsonPrimitive(download.fileName)
    download.coverFileName?.let { fields["coverFileName"] = JsonPrimitive(it) }
    fields["bytes"] = JsonPrimitive(download.bytes)
    fields["savedAt"] = JsonPrimitive(download.savedAt)
    if (download.tagged) fields["tagged"] = JsonPrimitive(true)
    return JsonObject(fields).toString()
}
