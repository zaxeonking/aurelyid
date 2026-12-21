package com.musicverse.shared.library

import com.musicverse.shared.domain.track.Track

/**
 * Aturan "playlist kembar" untuk semua jalur masuk (restore backup, tambah dari tautan Spotify, tambah dari akun
 * Spotify / YouTube Music). Dua playlist dianggap SAMA bila:
 *  - namanya sama setelah dirapikan ([playlistNameKey]: huruf kecil, tanda baca dibuang, spasi dipadatkan), DAN
 *  - isinya hampir sama: [DUPLICATE_OVERLAP] dari lagu playlist yang lebih kecil juga ada di yang lain
 *    (lagu dikenali lewat judul + artis utama [songKey], jadi Spotify dan YouTube Music, yang ID-nya beda, tetap cocok),
 *    atau salah satunya kosong (tidak ada yang bisa dibandingkan, nama sama sudah cukup).
 * Nama sama tetapi isi berbeda jauh = playlist berbeda (boleh masuk).
 */
const val DUPLICATE_OVERLAP = 0.7

/** Kunci nama: huruf kecil, hanya huruf/angka, spasi dipadatkan. Nama tanpa huruf/angka (emoji saja) memakai nama apa adanya. */
fun playlistNameKey(name: String): String {
    val sb = StringBuilder(name.length)
    var space = false
    for (ch in name.lowercase()) {
        if (ch.isLetterOrDigit()) {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(ch)
            space = false
        } else {
            space = true
        }
    }
    return sb.toString().ifEmpty { name.trim().lowercase() }
}

private fun tidy(text: String): String {
    val sb = StringBuilder(text.length)
    var space = false
    for (ch in text.lowercase()) {
        if (ch.isLetterOrDigit()) {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(ch)
            space = false
        } else {
            space = true
        }
    }
    return sb.toString()
}

/** Judul tanpa bagian dalam kurung / setelah " - " (mis. "(Remastered)", "- Live"), supaya versi layanan berbeda tetap cocok. */
private fun coreTitle(title: String): String {
    val noBrackets = title.replace(Regex("[\\(\\[][^\\)\\]]*[\\)\\]]"), " ")
    val head = noBrackets.substringBefore(" - ")
    return tidy(head).ifEmpty { tidy(title) }
}

private fun firstArtist(artistText: String): String {
    val first = artistText.split(',', '&', ';', '/').first().split(Regex("(?i)\\s+(feat\\.?|ft\\.?|featuring|x)\\s+")).first()
    return tidy(first)
}

/** Kunci "lagu yang sama" lintas layanan: judul inti + artis utama. */
fun songKey(
    title: String,
    artistText: String,
): String = coreTitle(title) + "|" + firstArtist(artistText)

fun songKey(track: Track): String = songKey(track.title, track.artistText)

/** Padanan murni: dua playlist sama menurut aturan di atas. [keysA]/[keysB] = [songKey] tiap lagu. */
fun isSamePlaylist(
    nameA: String,
    keysA: Set<String>,
    nameB: String,
    keysB: Set<String>,
): Boolean {
    if (playlistNameKey(nameA) != playlistNameKey(nameB)) return false
    if (keysA.isEmpty() || keysB.isEmpty()) return true
    val shared = if (keysA.size <= keysB.size) keysA.count { it in keysB } else keysB.count { it in keysA }
    return shared.toDouble() / minOf(keysA.size, keysB.size) >= DUPLICATE_OVERLAP
}

fun isSamePlaylist(
    nameA: String,
    tracksA: List<Track>,
    nameB: String,
    tracksB: List<Track>,
): Boolean = isSamePlaylist(nameA, tracksA.mapTo(HashSet()) { songKey(it) }, nameB, tracksB.mapTo(HashSet()) { songKey(it) })

/** Playlist yang sudah dikenal (untuk dibandingkan dengan calon yang masuk). [sourceId] = ID Spotify asal bila ada. */
class KnownPlaylist(
    val name: String,
    val keys: Set<String>,
    val sourceId: String?,
    /** ID/URL sumber lain yang berarti playlist yang sama (mis. ID koleksi Spotify). */
    val aliases: Set<String> = emptySet(),
)

/** Calon [name]/[keys]/[sourceId] kembar dengan salah satu [known]? Sumber sama (ID Spotify) otomatis kembar. */
fun isDuplicateOfAny(
    known: Collection<KnownPlaylist>,
    name: String,
    keys: Set<String>,
    sourceId: String? = null,
): Boolean =
    known.any { k ->
        (sourceId != null && (k.sourceId == sourceId || sourceId in k.aliases)) ||
            isSamePlaylist(k.name, k.keys, name, keys)
    }
