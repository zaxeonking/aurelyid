package com.musicverse.shared.share

import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.cleanPlaylistName
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Batas yang SAMA dengan SQL (`share_check_payload`); server tetap penentu akhir. */
const val MAX_SHARE_TRACKS: Int = MAX_USER_PLAYLIST_TRACKS
const val MAX_SHARE_PAYLOAD_CHARS: Int = 400_000
private const val MAX_TEXT = 200
private const val MAX_URL = 500

/** Satu lagu di tautan bagikan. Tanpa id internal: penerima membuat id sendiri. */
data class SharedTrack(
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Int?,
    val coverUrl: String?,
    /** Tautan lagu Spotify (kunci utama pencarian audio di penerima). */
    val url: String?,
    val isrc: String?,
    /** Hanya episode podcast: id `ytpod:...` (tidak bisa dicari lewat tautan Spotify). */
    val ref: String?,
) {
    /** [fallbackId] dipakai bila lagu bukan episode podcast. */
    fun toTrack(fallbackId: TrackId): Track =
        Track(
            id = if (ref != null) TrackId(ref) else fallbackId,
            title = title,
            artistText = artist,
            album = album,
            durationSeconds = durationSeconds,
            coverUrl = coverUrl,
            externalUrl = url,
            isrc = isrc,
        )
}

data class SharedPlaylist(
    val title: String,
    val tracks: List<SharedTrack>,
)

/** Hasil menyiapkan playlist untuk dibagikan; [skippedLocal] = lagu berkas perangkat (tidak bisa dibagikan). */
data class SharePrepared(
    val playlist: SharedPlaylist,
    val skippedLocal: Int,
    /** True bila daftar dipotong karena melewati batas jumlah/ukuran. */
    val truncated: Boolean,
)

private fun clip(
    text: String,
    max: Int,
): String = if (text.length > max) text.substring(0, max) else text

private fun Track.isLocal(): Boolean = externalUrl?.startsWith("local:") == true

/** Lagu dengan [Track.id] bukan podcast dan tanpa tautan Spotify tetap ikut (penerima mencari lewat judul + artis). */
private fun Track.toShared(): SharedTrack =
    SharedTrack(
        title = clip(title.trim(), MAX_TEXT),
        artist = clip(artistText.trim(), MAX_TEXT),
        album = clip(album.trim(), MAX_TEXT),
        durationSeconds = durationSeconds?.takeIf { it > 0 },
        coverUrl = coverUrl?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        url = externalUrl?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
        isrc = isrc?.takeIf { it.isNotBlank() }?.let { clip(it, 20) },
        ref = id.value.takeIf { it.startsWith(PODCAST_TRACK_PREFIX) && it.length <= MAX_TEXT },
    )

/**
 * Menyiapkan playlist: nama dibersihkan ([cleanPlaylistName]), lagu berkas perangkat dibuang, daftar dipotong ke batas
 * jumlah dan ukuran. Null bila nama kosong atau tidak ada lagu yang bisa dibagikan.
 */
fun prepareForShare(
    name: String,
    tracks: List<Track>,
): SharePrepared? {
    val title = cleanPlaylistName(name) ?: return null
    val shareable = tracks.filterNot { it.isLocal() }.filter { it.title.isNotBlank() }
    val skippedLocal = tracks.count { it.isLocal() }
    if (shareable.isEmpty()) return null
    val kept = ArrayList<SharedTrack>()
    var size = 0
    var truncated = false
    for (track in shareable) {
        val shared = track.toShared()
        val cost = shared.toJson().toString().length + 1
        if (kept.size >= MAX_SHARE_TRACKS || size + cost > MAX_SHARE_PAYLOAD_CHARS) {
            truncated = true
            break
        }
        kept += shared
        size += cost
    }
    return SharePrepared(SharedPlaylist(title, kept), skippedLocal, truncated)
}

/** Kunci pendek untuk menghemat ukuran: t judul, a artis, al album, d durasi, c sampul, u tautan, i isrc, r ref. */
internal fun SharedTrack.toJson(): JsonObject =
    buildJsonObject {
        put("t", title)
        if (artist.isNotEmpty()) put("a", artist)
        if (album.isNotEmpty()) put("al", album)
        durationSeconds?.let { put("d", it) }
        coverUrl?.let { put("c", it) }
        url?.let { put("u", it) }
        isrc?.let { put("i", it) }
        ref?.let { put("r", it) }
    }

fun SharedPlaylist.tracksJson(): JsonArray = JsonArray(tracks.map { it.toJson() })

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.contentOrNull

/**
 * Membaca [tracks] dari server. Null bila bukan array, kosong, melewati batas jumlah, atau ada lagu tanpa judul
 * (data rusak ditolak seluruhnya, bukan ditebak).
 */
fun parseSharedPlaylist(
    title: String,
    tracks: JsonElement?,
): SharedPlaylist? {
    val cleanTitle = cleanPlaylistName(title) ?: return null
    val array = tracks as? JsonArray ?: return null
    if (array.isEmpty() || array.size > MAX_SHARE_TRACKS) return null
    val parsed =
        array.map { element ->
            val obj = element as? JsonObject ?: return null
            val t = obj.text("t")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            SharedTrack(
                title = clip(t, MAX_TEXT),
                artist = clip(obj.text("a").orEmpty().trim(), MAX_TEXT),
                album = clip(obj.text("al").orEmpty().trim(), MAX_TEXT),
                durationSeconds = (obj["d"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 },
                coverUrl = obj.text("c")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
                url = obj.text("u")?.takeIf { it.startsWith("https://") && it.length <= MAX_URL },
                isrc = obj.text("i")?.takeIf { it.isNotBlank() }?.let { clip(it, 20) },
                ref = obj.text("r")?.takeIf { it.startsWith(PODCAST_TRACK_PREFIX) && it.length <= MAX_TEXT },
            )
        }
    return SharedPlaylist(cleanTitle, parsed)
}
