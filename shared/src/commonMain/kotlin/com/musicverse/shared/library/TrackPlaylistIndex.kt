package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track

/**
 * Indeks "lagu ini sudah ada di playlist mana" untuk label di baris lagu mana pun (hasil Cari, artis, album, jelajah,
 * Beranda, dll.). Kunci = [trackIdentity] (aturan "lagu sama" yang sama dengan sheet Tambah ke playlist, jadi label dan
 * penolakan duplikat selalu sepakat). Nilai = nama playlist, urutannya mengikuti Pustaka ([arrangeUserPlaylists]).
 *
 * "Lagu Disukai" TIDAK ikut: statusnya sudah ditunjukkan tombol hati, bukan label playlist. Playlist tanpa nama
 * tidak mungkin ada (`cleanPlaylistName`), tetapi nama kosong tetap dilewati supaya label tidak pernah "Sudah ada di ".
 */
class TrackPlaylistIndex internal constructor(
    private val names: Map<String, List<String>>,
    /**
     * Cadangan: kunci judul + artis pertama. Daftar lagu artis/album/jelajah datang dari katalog Deezer (ID dan tautan
     * lain dari lagu Spotify yang disimpan), jadi kunci [trackIdentity] tidak pernah cocok di sana. Hanya untuk label.
     */
    private val titleNames: Map<String, List<String>> = emptyMap(),
) {
    /** Nama playlist yang memuat [track], kosong bila belum ada di mana pun. */
    fun namesOf(track: Track): List<String> =
        names[trackIdentity(track)]
            ?: titleKey(track)?.let { titleNames[it] }
            ?: emptyList()

    /** Label siap tampil untuk [track]; null = tidak perlu label. */
    fun labelOf(track: Track): TrackPlaylistLabel? = trackPlaylistLabel(namesOf(track))

    val isEmpty: Boolean get() = names.isEmpty()

    companion object {
        val Empty = TrackPlaylistIndex(emptyMap())
    }
}

/**
 * Label baris lagu: [first] = nama playlist pertama, [more] = jumlah playlist LAIN (0 bila hanya satu).
 * Teks akhir disusun di lapisan tampilan (strings.xml), bukan di sini.
 */
data class TrackPlaylistLabel(
    val first: String,
    val more: Int,
)

private val FEAT_GROUP = Regex("""[(\[]\s*(feat|ft|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")

/** Huruf kecil tanpa tanda baca dan tanpa keterangan "(feat. ...)"; keterangan lain (movie ver., remix) tetap dibedakan. */
private fun normalizeTitle(text: String): String = text.replace(FEAT_GROUP, " ").lowercase().replace(NON_ALNUM, "")

/** `judul|artis pertama` ternormalisasi, atau null bila salah satunya kosong. */
internal fun titleKey(track: Track): String? {
    val title = normalizeTitle(track.title)
    val artist = normalizeTitle(track.artistText.split(',', '&', ';').firstOrNull().orEmpty())
    return if (title.isEmpty() || artist.isEmpty()) null else "$title|$artist"
}

internal fun trackPlaylistLabel(names: List<String>): TrackPlaylistLabel? {
    val first = names.firstOrNull() ?: return null
    return TrackPlaylistLabel(first, names.size - 1)
}

/**
 * Bangun indeks dari semua playlist pengguna; dihitung ulang tiap daftar playlist berubah (sekali, bukan per baris).
 * [collections] = playlist di Koleksi (hasil tempel tautan; pasangan nama + lagu), dicatat sesudah Playlist saya.
 */
fun buildTrackPlaylistIndex(
    playlists: List<UserPlaylist>,
    collections: List<Pair<String, List<Track>>> = emptyList(),
    /** Bukan null = "Lagu Disukai" ikut dicatat dengan nama ini (untuk label "tersimpan di mana pun"; bawaan: tidak ikut). */
    likedName: String? = null,
    /** Sumber lain yang dicatat paling akhir (mis. "Unduhan" + lagu yang sudah diunduh). */
    extras: List<Pair<String, List<Track>>> = emptyList(),
): TrackPlaylistIndex {
    val map = HashMap<String, MutableList<String>>()
    val byTitle = HashMap<String, MutableList<String>>()

    fun record(
        name: String,
        tracks: List<Track>,
    ) {
        // Satu lagu bisa muncul dua kali di satu playlist (data impor); nama playlist dicatat sekali.
        val seen = HashSet<String>()
        val seenTitle = HashSet<String>()
        for (t in tracks) {
            val key = trackIdentity(t)
            if (seen.add(key)) map.getOrPut(key) { ArrayList(1) }.add(name)
            val tk = titleKey(t)
            if (tk != null && seenTitle.add(tk)) byTitle.getOrPut(tk) { ArrayList(1) }.add(name)
        }
    }
    for (p in arrangeUserPlaylists(playlists)) {
        if (isBuiltInPlaylistId(p.id) || p.name.isBlank()) continue
        record(p.name, p.tracks)
    }
    for ((name, tracks) in collections) {
        if (name.isBlank()) continue
        record(name, tracks)
    }
    if (likedName != null && likedName.isNotBlank()) {
        playlists.firstOrNull { it.id == LIKED_ID }?.let { record(likedName, it.tracks) }
    }
    for ((name, tracks) in extras) {
        if (name.isBlank()) continue
        record(name, tracks)
    }
    return if (map.isEmpty()) TrackPlaylistIndex.Empty else TrackPlaylistIndex(map, byTitle)
}

/** Lagu [entryId] (ID entri di dalam playlist, bukan ID Spotify) yang harus dibuang dari playlist [playlistId]. */
data class PlaylistRemoval(
    val playlistId: String,
    val playlistName: String,
    val entryId: String,
)

/**
 * Tombol ✓ "sudah ada di playlist" ditekan lagi = keluarkan lagu dari playlist. Bila lagu ada di beberapa playlist, yang dipilih
 * adalah yang paling baru diubah (hampir selalu yang baru saja ditambahi lewat tombol yang sama); seri = urutan Pustaka.
 * "Lagu Disukai" tidak pernah dipilih (statusnya milik tombol hati). Null = tidak ada yang bisa dikeluarkan.
 */
fun removalTarget(
    playlists: List<UserPlaylist>,
    track: Track,
): PlaylistRemoval? {
    val identity = trackIdentity(track)
    var best: PlaylistRemoval? = null
    var bestAt = Long.MIN_VALUE
    for (p in arrangeUserPlaylists(playlists)) {
        if (isBuiltInPlaylistId(p.id)) continue
        val entry = p.tracks.firstOrNull { trackIdentity(it) == identity } ?: continue
        if (p.updatedAt > bestAt) {
            bestAt = p.updatedAt
            best = PlaylistRemoval(p.id, p.name, entry.id.value)
        }
    }
    return best
}
