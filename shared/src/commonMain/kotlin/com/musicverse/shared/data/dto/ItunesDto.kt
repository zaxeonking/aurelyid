package com.musicverse.shared.data.dto

import kotlinx.serialization.json.JsonElement

/** Satu baris iTunes (`ItunesRow`): bisa artis (`wrapperType` "artist"/`musicArtist`) atau lagu ("track"). */
data class ItunesRowDto(
    val wrapperType: String?,
    /** ID bila "truthy" (angka != 0). */
    val artistId: String?,
    val artistName: String?,
    /** Angka (termasuk 0) atau string apa adanya (`??`). */
    val trackId: String?,
    val trackName: String?,
    val collectionName: String?,
    val trackTimeMillis: Double?,
    val artworkUrl100: String?,
    val trackViewUrl: String?,
    /** `podcast-episode` / `music-video` / `song`; null bila tidak ada. */
    val kind: String? = null,
    /** Cuplikan resmi (lagu 30 dtk; klip video musik). BUKAN audio penuh. */
    val previewUrl: String? = null,
    /** Berkas audio PENUH episode podcast (dari umpan RSS acara). */
    val episodeUrl: String? = null,
    val artworkUrl600: String? = null,
    /** ID acara podcast (baris `entity=podcast`) atau ID acara induk (baris episode). */
    val collectionId: String? = null,
)

fun parseItunesRows(rows: List<JsonElement>): List<ItunesRowDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        ItunesRowDto(
            wrapperType = obj["wrapperType"].stringOrNull(),
            artistId = obj["artistId"].truthyIdOrNull(),
            artistName = obj["artistName"].stringOrNull(),
            trackId = obj["trackId"].idTextOrNull(),
            trackName = obj["trackName"].stringOrNull(),
            collectionName = obj["collectionName"].stringOrNull(),
            trackTimeMillis = obj["trackTimeMillis"].numberOrNull(),
            artworkUrl100 = obj["artworkUrl100"].stringOrNull(),
            trackViewUrl = obj["trackViewUrl"].stringOrNull(),
            kind = obj["kind"].stringOrNull(),
            previewUrl = obj["previewUrl"].stringOrNull(),
            episodeUrl = obj["episodeUrl"].stringOrNull(),
            artworkUrl600 = obj["artworkUrl600"].stringOrNull(),
            collectionId = obj["collectionId"].idTextOrNull(),
        )
    }
