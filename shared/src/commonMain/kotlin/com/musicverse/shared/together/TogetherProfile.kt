package com.musicverse.shared.together

/*
 * Profil publik di chat publik: kartu yang terbuka saat avatar pengirim diketuk (menit sebulan terakhir, jumlah putaran,
 * lagu dan artis andalan). Ringkasan dihitung di perangkat pemiliknya dari riwayat putarnya sendiri, dikirim ke Worker (`profile`),
 * lalu dibaca anggota lain lewat `pget` / `pprofile`. Hanya angka dan daftar pendek; tanpa riwayat lengkap, tanpa email, tanpa uid.
 */

const val PROFILE_MAX_SONGS = 5
const val PROFILE_MAX_ARTISTS = 8

data class PublicProfileSong(
    val title: String,
    val artist: String,
    val cover: String? = null,
    /** Berapa kali diputar dalam 30 hari. */
    val count: Int = 0,
)

data class PublicProfileArtist(
    val name: String,
    /** Berapa kali diputar (semua lagunya) dalam 30 hari. */
    val count: Int = 0,
    /** Foto/sampul https; Worker tidak punya foto artis, jadi biasanya sampul lagu andalan artis itu. */
    val img: String? = null,
)

/** Ringkasan milik sendiri untuk diunggah. [handle] = @nama dari nama tampil (huruf kecil, a-z 0-9 . _), bukan email. */
data class PublicProfileSummary(
    val handle: String? = null,
    /** Untuk kartu identitas (sama dengan kartu di Pengaturan): lagu unik di semua playlist, jumlah playlist (tanpa Disukai), jumlah Disukai. */
    val libSongs: Int = 0,
    val libLists: Int = 0,
    val libLikes: Int = 0,
    /** Seluruh putaran di Riwayat (bukan 30 hari): menentukan gelar pendengar bersama [libSongs]. */
    val totalPlays: Int = 0,
    /** Artis teratas sepanjang riwayat (seperti kartu di Pengaturan). */
    val topArtist: String? = null,
    /** Tipe pendengar Rekap ([com.musicverse.shared.history.RecapPersona] name) dan pola waktu 30 hari. */
    val persona: String? = null,
    /** 24 nilai (jam lokal 0..23) atau kosong. */
    val hourly: List<Int> = emptyList(),
    /** 7 nilai (Senin = 0) atau kosong. */
    val weekly: List<Int> = emptyList(),
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val activeDays: Int = 0,
    val newTracks: Int = 0,
    val minutes: Int = 0,
    val plays: Int = 0,
    val songs: List<PublicProfileSong> = emptyList(),
    val artists: List<PublicProfileArtist> = emptyList(),
)

/** Profil anggota lain dari server. [sinceMs] = kapan profil ini pertama tercatat (untuk "Joined <bulan tahun>"). */
data class PublicProfile(
    val id: String,
    val name: String,
    val handle: String?,
    val avatar: String?,
    val sinceMs: Long,
    val libSongs: Int,
    val libLists: Int,
    val libLikes: Int,
    val totalPlays: Int,
    val topArtist: String?,
    val persona: String?,
    val hourly: List<Int>,
    val weekly: List<Int>,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val newTracks: Int,
    val minutes: Int,
    val plays: Int,
    val songs: List<PublicProfileSong>,
    val artists: List<PublicProfileArtist>,
)

/** Keadaan satu permintaan profil di klien. */
sealed interface PublicProfileEntry {
    /** Permintaan terkirim, jawaban belum datang. */
    data object Loading : PublicProfileEntry

    data class Found(
        val profile: PublicProfile,
    ) : PublicProfileEntry

    /** Server tidak punya ringkasannya (pemilik belum pernah mengunggah, atau tamu). UI memakai nama dari pesan obrolan. */
    data object Missing : PublicProfileEntry
}

/** @handle dari nama tampil: huruf kecil, hanya a-z 0-9 . _ (maks. 24). Null bila kurang dari 2 karakter. */
fun profileHandleOf(displayName: String): String? {
    val h = displayName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }.take(24)
    return h.takeIf { it.length >= 2 }
}

/**
 * Ringkasan profil dari riwayat putar SENDIRI: 30 hari terakhir (menit dengar, jumlah putaran, lagu dan artis teratas). Foto artis tidak tersedia di perangkat, jadi gambar artis = sampul lagu terbaru yang memuatnya.
 * Fungsi murni: waktu dan zona waktu diberikan pemanggil, seperti `computeRecap`.
 */
fun buildProfileSummary(
    log: List<com.musicverse.shared.domain.history.PlayLogEntry>,
    displayName: String,
    nowMs: Long,
    /** Angka perpustakaan untuk kartu identitas: lagu unik, playlist (tanpa Disukai), Disukai. */
    librarySongs: Int = 0,
    libraryPlaylists: Int = 0,
    libraryLikes: Int = 0,
    offsetMs: (Long) -> Long,
): PublicProfileSummary {
    val stats = com.musicverse.shared.history.computeRecap(log, com.musicverse.shared.history.RecapPeriod.Month, nowMs, offsetMs)
    val coverByArtist = HashMap<String, String>()
    for (e in log.sortedByDescending { it.at }) {
        val cover = e.track.coverUrl?.takeIf { it.startsWith("https://") } ?: continue
        for (a in com.musicverse.shared.home.splitArtists(e.track.artistText)) coverByArtist.getOrPut(a) { cover }
        if (coverByArtist.size >= 200) break
    }
    return PublicProfileSummary(
        handle = profileHandleOf(displayName),
        libSongs = librarySongs,
        libLists = libraryPlaylists,
        libLikes = libraryLikes,
        totalPlays = log.size,
        topArtist = com.musicverse.shared.home.topArtistsOf(log, 1).firstOrNull()?.name,
        persona = stats.persona.name,
        hourly = stats.hourly,
        weekly = stats.weekly,
        uniqueTracks = stats.uniqueTracks,
        uniqueArtists = stats.uniqueArtists,
        activeDays = stats.activeDays,
        newTracks = stats.newTracks,
        minutes = (stats.listeningMs / 60_000L).coerceAtMost(10_000_000L).toInt(),
        plays = stats.plays,
        songs = stats.topTracks.take(PROFILE_MAX_SONGS).map { PublicProfileSong(it.track.title, it.track.artistText, it.track.coverUrl, it.count) },
        artists = stats.topArtists.take(PROFILE_MAX_ARTISTS).map { PublicProfileArtist(it.name, it.count, coverByArtist[it.name]) },
    )
}
