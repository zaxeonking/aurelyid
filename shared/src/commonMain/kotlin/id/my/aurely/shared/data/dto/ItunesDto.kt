package id.my.aurely.shared.data.dto

import kotlinx.serialization.json.JsonElement

data class ItunesRowDto(
    val wrapperType: String?,
    val artistId: String?,
    val artistName: String?,
    val trackId: String?,
    val trackName: String?,
    val collectionName: String?,
    val trackTimeMillis: Double?,
    val artworkUrl100: String?,
    val trackViewUrl: String?,
    val kind: String? = null,
    val previewUrl: String? = null,
    val episodeUrl: String? = null,
    val artworkUrl600: String? = null,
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
