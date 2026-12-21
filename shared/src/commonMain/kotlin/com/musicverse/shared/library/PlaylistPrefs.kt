package com.musicverse.shared.library

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put

/** Kunci legacy `musicverse:playlist-prefs:v1` dipertahankan (diimpor sebagai `Setting`). */
const val PLAYLIST_PREFS_KEY = "musicverse:playlist-prefs:v1"

/**
 * Preferensi Playlist (legacy `playlistPrefs.ts`). [autoAddOpened] bawaan MATI: playlist Spotify yang baru dibuka
 * langsung dibuat sebagai playlist. [confirmMove] bawaan NYALA: minta konfirmasi sebelum memindahkan lagu.
 */
data class PlaylistPrefs(
    val autoAddOpened: Boolean = false,
    val confirmMove: Boolean = true,
)

/** Saklar "Tambah otomatis saat playlist dibuka" (`setPrefs({ autoAddOpened: !prefs.autoAddOpened })` legacy). */
fun PlaylistPrefs.toggleAutoAdd(): PlaylistPrefs = copy(autoAddOpened = !autoAddOpened)

/** Saklar "Tanya dulu sebelum memindahkan lagu" (`setPrefs({ confirmMove: !prefs.confirmMove })` legacy). */
fun PlaylistPrefs.toggleConfirmMove(): PlaylistPrefs = copy(confirmMove = !confirmMove)

/**
 * Padanan `load()` legacy: bukan objek = bawaan; `autoAddOpened` hanya `true` sungguhan yang menyalakan;
 * `confirmMove` hanya `false` sungguhan yang mematikan (string "true"/"false" diabaikan).
 */
fun parsePlaylistPrefs(raw: String?): PlaylistPrefs {
    if (raw == null) return PlaylistPrefs()
    val obj =
        try {
            Json.parseToJsonElement(raw) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return PlaylistPrefs()
    fun flag(name: String): Boolean? = (obj[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    return PlaylistPrefs(
        autoAddOpened = flag("autoAddOpened") == true,
        confirmMove = flag("confirmMove") != false,
    )
}

fun encodePlaylistPrefs(prefs: PlaylistPrefs): String =
    buildJsonObject {
        put("autoAddOpened", prefs.autoAddOpened)
        put("confirmMove", prefs.confirmMove)
    }.toString()

/** Preferensi Playlist di [KeyValueStore]. Bacaan rusak = bawaan; tulis gagal dikembalikan, tidak dilempar. */
class PlaylistPrefsStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): PlaylistPrefs = parsePlaylistPrefs(store.get(PLAYLIST_PREFS_KEY))

    suspend fun update(change: (PlaylistPrefs) -> PlaylistPrefs): AppResult<Unit> =
        store.set(PLAYLIST_PREFS_KEY, encodePlaylistPrefs(change(read())))
}
