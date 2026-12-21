package com.musicverse.shared.home

import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pengode/pembaca data cache Beranda. Cache hanya salinan yang bisa dibuang, jadi pembaca bersifat ketat pada
 * kolom wajib dan longgar pada sisanya: data rusak/berbentuk lain (termasuk cache legacy `mv:home:*` yang memakai
 * nama kolom TypeScript) menghasilkan null = "tidak ada salinan", bukan galat.
 */
interface CacheCodec<T : Any> {
    fun encode(value: T): JsonElement

    /** null = bentuk tidak dikenal. */
    fun decode(element: JsonElement): T?
}

private fun JsonObjectBuilder.putText(
    key: String,
    value: String?,
) {
    if (value == null) put(key, JsonNull) else put(key, value)
}

private fun JsonElement?.intNumberOrNull(): Int? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }?.toInt()

private fun JsonElement?.longNumberOrNull(): Long? =
    numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }?.toLong()

object TrackCodec : CacheCodec<Track> {
    override fun encode(value: Track): JsonElement =
        buildJsonObject {
            put("id", value.id.value)
            put("title", value.title)
            put("artistText", value.artistText)
            put("album", value.album)
            val duration = value.durationSeconds
            if (duration == null) put("durationSeconds", JsonNull) else put("durationSeconds", duration)
            putText("coverUrl", value.coverUrl)
            putText("externalUrl", value.externalUrl)
            putText("isrc", value.isrc)
        }

    override fun decode(element: JsonElement): Track? {
        val o = element.asObjectOrNull() ?: return null
        val id = o["id"].stringOrNull() ?: return null
        val title = o["title"].stringOrNull() ?: return null
        val artist = o["artistText"].stringOrNull() ?: return null
        return Track(
            id = TrackId(id),
            title = title,
            artistText = artist,
            album = o["album"].stringOrNull() ?: "",
            durationSeconds = o["durationSeconds"].intNumberOrNull(),
            coverUrl = o["coverUrl"].stringOrNull(),
            externalUrl = o["externalUrl"].stringOrNull(),
            isrc = o["isrc"].stringOrNull(),
        )
    }
}

object ArtistCodec : CacheCodec<Artist> {
    override fun encode(value: Artist): JsonElement =
        buildJsonObject {
            put("id", value.id)
            put("name", value.name)
            putText("pictureUrl", value.pictureUrl)
            put("fans", value.fans)
        }

    override fun decode(element: JsonElement): Artist? {
        val o = element.asObjectOrNull() ?: return null
        return Artist(
            id = o["id"].stringOrNull() ?: return null,
            name = o["name"].stringOrNull() ?: return null,
            pictureUrl = o["pictureUrl"].stringOrNull(),
            fans = o["fans"].longNumberOrNull() ?: 0L,
        )
    }
}

object GenreCodec : CacheCodec<Genre> {
    override fun encode(value: Genre): JsonElement =
        buildJsonObject {
            put("id", value.id)
            put("name", value.name)
            putText("pictureUrl", value.pictureUrl)
        }

    override fun decode(element: JsonElement): Genre? {
        val o = element.asObjectOrNull() ?: return null
        return Genre(
            id = o["id"].stringOrNull() ?: return null,
            name = o["name"].stringOrNull() ?: return null,
            pictureUrl = o["pictureUrl"].stringOrNull(),
        )
    }
}

object PlaylistHitCodec : CacheCodec<PlaylistHit> {
    override fun encode(value: PlaylistHit): JsonElement =
        buildJsonObject {
            put("id", value.id)
            put("title", value.title)
            putText("coverUrl", value.coverUrl)
            putText("coverXlUrl", value.coverXlUrl)
            put("trackCount", value.trackCount)
            putText("createdBy", value.createdBy)
            putText("description", value.description)
        }

    override fun decode(element: JsonElement): PlaylistHit? {
        val o = element.asObjectOrNull() ?: return null
        return PlaylistHit(
            id = o["id"].stringOrNull() ?: return null,
            title = o["title"].stringOrNull() ?: return null,
            coverUrl = o["coverUrl"].stringOrNull(),
            coverXlUrl = o["coverXlUrl"].stringOrNull(),
            trackCount = o["trackCount"].intNumberOrNull() ?: 0,
            createdBy = o["createdBy"].stringOrNull(),
            description = o["description"].stringOrNull(),
        )
    }
}

object NewAlbumHitCodec : CacheCodec<NewAlbumHit> {
    override fun encode(value: NewAlbumHit): JsonElement =
        buildJsonObject {
            put("id", value.id)
            put("title", value.title)
            put("artistName", value.artistName)
            putText("coverUrl", value.coverUrl)
        }

    override fun decode(element: JsonElement): NewAlbumHit? {
        val o = element.asObjectOrNull() ?: return null
        return NewAlbumHit(
            id = o["id"].stringOrNull() ?: return null,
            title = o["title"].stringOrNull() ?: return null,
            artistName = o["artistName"].stringOrNull() ?: "",
            coverUrl = o["coverUrl"].stringOrNull(),
        )
    }
}

object PlaylistHitWithTracksCodec : CacheCodec<PlaylistHitWithTracks> {
    private val tracks = ListCodec(TrackCodec)

    override fun encode(value: PlaylistHitWithTracks): JsonElement =
        buildJsonObject {
            put("playlist", PlaylistHitCodec.encode(value.playlist))
            put("tracks", tracks.encode(value.tracks))
        }

    override fun decode(element: JsonElement): PlaylistHitWithTracks? {
        val o = element.asObjectOrNull() ?: return null
        val playlist = PlaylistHitCodec.decode(o["playlist"] ?: return null) ?: return null
        val list = tracks.decode(o["tracks"] ?: return null) ?: return null
        return PlaylistHitWithTracks(playlist, list)
    }
}

/** Satu string. */
object TextCodec : CacheCodec<String> {
    override fun encode(value: String): JsonElement = JsonPrimitive(value)

    override fun decode(element: JsonElement): String? = element.stringOrNull()
}

/**
 * Daftar: SEMUA elemen harus terbaca. Satu elemen rusak = seluruh salinan dianggap tidak ada (lebih aman daripada
 * menampilkan daftar yang diam-diam terpotong).
 */
class ListCodec<T : Any>(
    private val item: CacheCodec<T>,
) : CacheCodec<List<T>> {
    override fun encode(value: List<T>): JsonElement = JsonArray(value.map { item.encode(it) })

    override fun decode(element: JsonElement): List<T>? {
        val array = element as? JsonArray ?: return null
        val out = ArrayList<T>(array.size)
        for (el in array) out += item.decode(el) ?: return null
        return out
    }
}
