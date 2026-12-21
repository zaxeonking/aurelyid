package com.musicverse.shared.data.mapper

import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.DeezerAlbumDto
import com.musicverse.shared.data.dto.DeezerArtistDto
import com.musicverse.shared.data.dto.DeezerGenreDto
import com.musicverse.shared.data.dto.DeezerTrackDto
import com.musicverse.shared.data.dto.ItunesRowDto
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.secondsFromMillis

/** Satu artis iTunes ber-nama sama boleh punya beberapa profil ("Ungu" dan "UNGU"): ambil paling banyak segini. */
const val MAX_ITUNES_PROFILES = 3

private const val ITUNES_BASE = "https://itunes.apple.com"
private const val DEEZER_SEARCH_PAGE = "https://www.deezer.com/search/"
private const val DEEZER_DEFAULT_PICTURE_MD5 = "d41d8cd98f00b204e9800998ecf8427e"

private fun String?.blankToNull(): String? = this?.ifEmpty { null }

/* ---------- Artis ---------- */

/**
 * Padanan `pictureOf`: `picture_big` lalu `picture_medium`; foto bawaan Deezer (siluet abu-abu: alamat tanpa kode
 * gambar `/artist//` atau md5 string kosong) dianggap tidak ada supaya UI memakai gradien. null = tidak ada foto.
 */
fun DeezerArtistDto.pictureUrl(): String? {
    val url = pictureBig.orEmpty().ifEmpty { pictureMedium.orEmpty() }
    val isDefault = url.contains("/artist//") || url.contains(DEEZER_DEFAULT_PICTURE_MD5)
    return if (isDefault) null else url.ifEmpty { null }
}

private fun DeezerArtistDto.toArtist(fans: Long? = null): Artist? {
    val artistId = id ?: return null
    val artistName = name?.ifEmpty { null } ?: return null
    return Artist(
        id = artistId,
        name = artistName,
        pictureUrl = pictureUrl(),
        fans = fans ?: this.fans?.toLong() ?: 0L,
    )
}

/**
 * Padanan `searchArtists` setelah respons: baris tanpa ID/nama dibuang, ID ganda dibuang (yang pertama tetap),
 * lalu urut penggemar terbanyak dulu (stabil: yang sama banyak tetap urutan relevansi Deezer).
 */
fun mapArtistSearch(rows: List<DeezerArtistDto>): List<Artist> {
    val seen = HashSet<String>()
    val out = ArrayList<Artist>()
    for (row in rows) {
        val artist = row.toArtist() ?: continue
        if (seen.add(artist.id)) out.add(artist)
    }
    return out.sortedByDescending { it.fans }
}

/**
 * Padanan `fetchChartArtists` dan `fetchGenreArtists`: tanpa dedupe dan tanpa pengurutan (urutan chart Deezer);
 * baris tanpa ID/nama dibuang.
 */
fun mapArtistChart(rows: List<DeezerArtistDto>): List<Artist> = rows.mapNotNull { it.toArtist() }

/** Padanan `searchTrackArtist` (artis dari hasil teratas pencarian lagu); penggemar selalu 0. */
fun mapTrackArtist(row: DeezerArtistDto?): Artist? = row?.toArtist(fans = 0L)

/* ---------- Genre ---------- */

/** Padanan `fetchGenres`: baris tanpa ID (0 = "Semua" juga jatuh di sini) atau nama dibuang. */
fun mapGenres(rows: List<DeezerGenreDto>): List<Genre> =
    rows.mapNotNull { row ->
        val genreId = row.id ?: return@mapNotNull null
        val genreName = row.name?.ifEmpty { null } ?: return@mapNotNull null
        Genre(genreId, genreName, row.pictureMedium.blankToNull())
    }

/* ---------- Album ---------- */

private val ALBUM_KIND =
    mapOf("album" to "Album", "single" to "Single", "ep" to "EP", "compile" to "Compilation")

private fun albumKindOf(recordType: String?): String {
    val kind = (recordType ?: "").lowercase()
    return ALBUM_KIND[kind] ?: if (kind.isNotEmpty()) kind.substring(0, 1).uppercase() + kind.substring(1) else "Album"
}

/**
 * Padanan `fetchArtistAlbums` setelah respons: baris tanpa ID/judul dibuang, terbaru dulu menurut `release_date`
 * (teks, tanggal kosong paling akhir, sort stabil), satu album per judul ternormalisasi (yang terbaru).
 * `record_type` dipetakan (album/single/ep/compile) atau diberi huruf depan besar; kosong -> "Album".
 */
fun mapArtistAlbums(rows: List<DeezerAlbumDto>): List<Album> {
    val sorted =
        rows
            .filter { !it.id.isNullOrEmpty() && !it.title.isNullOrEmpty() }
            .sortedWith(compareByDescending<DeezerAlbumDto> { it.releaseDate.orEmpty() })
    val seen = HashSet<String>()
    val out = ArrayList<Album>()
    for (row in sorted) {
        if (!seen.add(normalizeSearchText(row.title.orEmpty()))) continue
        out.add(
            Album(
                id = row.id.orEmpty(),
                title = row.title.orEmpty(),
                coverUrl = row.coverMedium.blankToNull(),
                year = row.releaseDate.orEmpty().take(4).ifEmpty { null },
                kind = albumKindOf(row.recordType),
                derivedLocally = false,
            ),
        )
    }
    return out
}

/**
 * Padanan `albumsFromSongs` (cadangan): kelompokkan lagu menurut nama album (dipangkas, kunci ternormalisasi);
 * sampul = sampul pertama yang tidak kosong; ID `local:<kunci>`; jenis "N lagu"; urutan = kemunculan pertama.
 */
fun albumsFromTracks(tracks: List<Track>): List<Album> {
    class Group(
        val title: String,
        var cover: String?,
        var count: Int,
    )

    val groups = LinkedHashMap<String, Group>()
    for (track in tracks) {
        val title = track.album.trimJs()
        if (title.isEmpty()) continue
        val key = normalizeSearchText(title)
        val group = groups[key]
        if (group != null) {
            group.count += 1
            if (group.cover == null && track.coverUrl != null) group.cover = track.coverUrl
        } else {
            groups[key] = Group(title, track.coverUrl, 1)
        }
    }
    return groups.map { (key, group) ->
        Album(
            id = "local:$key",
            title = group.title,
            coverUrl = group.cover,
            year = null,
            kind = "${group.count} ${if (group.count == 1) "song" else "songs"}",
            derivedLocally = true,
        )
    }
}

/* ---------- Lagu (ID berawalan dz-/it-, keputusan O1) ---------- */

private fun deezerSearchUrl(title: String) = DEEZER_SEARCH_PAGE + encodeUriComponent(title)

/**
 * Padanan `mapDeezerRows`: baris tanpa judul dibuang; ID `dz-<id>` (angka 0 tetap "dz-0"; tanpa ID -> nomor urut
 * di antara lagu yang DITERIMA); `link` null -> halaman pencarian Deezer, tetapi `link` KOSONG tetap kosong (`??`).
 */
fun mapDeezerTracks(rows: List<DeezerTrackDto>): List<Track> {
    val out = ArrayList<Track>()
    for (row in rows) {
        val title = row.title?.ifEmpty { null } ?: continue
        out.add(
            Track(
                id = TrackId("dz-${row.id ?: out.size}"),
                title = title,
                artistText = row.artistName.orEmpty(),
                album = row.albumTitle.orEmpty(),
                durationSeconds = secondsFromMillis((row.duration ?: 0.0) * 1000),
                coverUrl = row.albumCoverMedium.blankToNull(),
                externalUrl = row.link ?: deezerSearchUrl(title),
                isrc = null,
            ),
        )
    }
    return out
}

/**
 * Padanan `fetchAlbumSongs`: lagu satu album. ID `dz-<id>` atau `dz-<albumId>-<urut>`; artis cadangan = [artistName];
 * nama album dan sampul diambil dari [album], bukan dari baris lagu.
 */
fun mapAlbumTracks(
    rows: List<DeezerTrackDto>,
    album: Album,
    artistName: String,
): List<Track> {
    val out = ArrayList<Track>()
    for (row in rows) {
        val title = row.title?.ifEmpty { null } ?: continue
        out.add(
            Track(
                id = TrackId("dz-${row.id ?: "${album.id}-${out.size}"}"),
                title = title,
                artistText = row.artistName ?: artistName,
                album = album.title,
                durationSeconds = secondsFromMillis((row.duration ?: 0.0) * 1000),
                coverUrl = album.coverUrl,
                externalUrl = row.link ?: deezerSearchUrl(title),
                isrc = null,
            ),
        )
    }
    return out
}

/**
 * Padanan `itunesProfiles`: ID profil artis iTunes yang namanya SAMA PERSIS dengan [artistName] (dinormalisasi),
 * tanpa duplikat, paling banyak [MAX_ITUNES_PROFILES], urutan respons.
 */
fun pickItunesProfileIds(
    rows: List<ItunesRowDto>,
    artistName: String,
): List<String> {
    val wanted = normalizeSearchText(artistName)
    val ids = ArrayList<String>()
    for (row in rows) {
        val id = row.artistId ?: continue
        val name = row.artistName?.ifEmpty { null } ?: continue
        if (normalizeSearchText(name) != wanted) continue
        if (id !in ids) ids.add(id)
        if (ids.size >= MAX_ITUNES_PROFILES) break
    }
    return ids
}

/**
 * Padanan `itunesSongs`: baris artis (`wrapperType` bukan "track") dan baris tanpa judul dibuang; ID `it-<trackId>`
 * atau `it-<profileId>-<urut>`; sampul 100x100 dinaikkan ke 300x300 (kemunculan PERTAMA saja, seperti `replace` JS).
 */
fun mapItunesTracks(
    rows: List<ItunesRowDto>,
    profileId: String,
): List<Track> {
    val out = ArrayList<Track>()
    for (row in rows) {
        if (row.wrapperType != "track") continue
        val title = row.trackName?.ifEmpty { null } ?: continue
        out.add(
            Track(
                id = TrackId("it-${row.trackId ?: "$profileId-${out.size}"}"),
                title = title,
                artistText = row.artistName.orEmpty(),
                album = row.collectionName.orEmpty(),
                durationSeconds = secondsFromMillis(row.trackTimeMillis),
                coverUrl = row.artworkUrl100.orEmpty().replaceFirst("100x100", "300x300").ifEmpty { null },
                externalUrl = row.trackViewUrl ?: "$ITUNES_BASE/search?term=${encodeUriComponent(title)}",
                isrc = null,
            ),
        )
    }
    return out
}

/**
 * Padanan bagian gabung `fetchArtistSongs` (sesudah semua respons ada). [deezerTop] = 100 lagu terpopuler Deezer;
 * [profileSongs] = lagu tiap profil iTunes yang BERHASIL dimuat (yang gagal dibuang pemanggil, seperti
 * `Promise.allSettled`). Profil iTunes diterima hanya bila ada lagunya yang judulnya (ternormalisasi) juga ada di
 * daftar Deezer (mencegah artis lain ber-nama sama); bila Deezer kosong, profil PERTAMA dipakai. Hasil: Deezer dulu,
 * lalu iTunes, satu lagu per judul ternormalisasi (yang lebih dulu menang).
 */
fun mergeArtistTracks(
    deezerTop: List<Track>,
    profileSongs: List<List<Track>>,
): List<Track> {
    fun keyOf(track: Track) = normalizeSearchText(track.title)

    val deezerKeys = deezerTop.map(::keyOf).toSet()
    val accepted =
        if (deezerTop.isEmpty()) {
            profileSongs.take(1)
        } else {
            profileSongs.filter { songs -> songs.any { keyOf(it) in deezerKeys } }
        }
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    for (track in deezerTop + accepted.flatten()) {
        if (seen.add(keyOf(track))) out.add(track)
    }
    return out
}
