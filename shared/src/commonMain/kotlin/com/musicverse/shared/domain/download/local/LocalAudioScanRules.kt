package com.musicverse.shared.domain.download.local

import com.musicverse.shared.data.dto.LocalAudioDto

/** Folder salinan publik (`MediaExporter.SUBDIR` di bawah `Music/`), huruf kecil, untuk menyaring hasil pemindaian. */
const val MEDIA_EXPORT_DIR: String = "music/musicverse/"

/** Nilai pengganti MediaStore untuk judul/artis yang tidak diketahui. */
const val MEDIA_STORE_UNKNOWN: String = "<unknown>"

/** Pindai ulang saat app kembali aktif paling cepat tiap ini (`RESUME_RESCAN_MS` di `localMusic.ts`). */
const val LOCAL_RESCAN_MIN_GAP_MS: Long = 5_000L

/**
 * Satu baris MediaStore Audio yang sudah dibaca adaptor. [relativePath] dan [owner] hanya ada di Android 10+ ([data]
 * di versi lebih lama); yang tidak ada = null. Judul/artis/album "tidak ada" = teks kosong (kolom NULL).
 * [dateAddedSeconds] = `DATE_ADDED` (detik).
 */
data class MediaStoreAudioRow(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val size: Long,
    val dateAddedSeconds: Long,
    val displayName: String,
    val relativePath: String?,
    val data: String?,
    val owner: String?,
)

/**
 * Padanan `LocalAudioScanner.isOwnFile`: berkas milik MusicVerse sendiri tidak boleh muncul di folder Lokal
 * (tercampur dengan unduhan). Milik app = pemilik paket sama (tanpa membedakan huruf), ada di `Music/MusicVerse/`,
 * atau ada di `Android/data/<paket>/`. Garis miring terbalik dianggap `/`.
 */
fun isOwnMediaFile(
    relativePath: String?,
    data: String?,
    owner: String?,
    packageName: String,
): Boolean {
    val own = packageName.lowercase()
    if (owner != null && owner.equals(packageName, ignoreCase = true)) return true
    if (relativePath != null) {
        val r = relativePath.lowercase().replace('\\', '/')
        if (r.startsWith(MEDIA_EXPORT_DIR) || r.contains("android/data/$own/")) return true
    }
    if (data != null) {
        val d = data.lowercase().replace('\\', '/')
        if (d.contains("/$MEDIA_EXPORT_DIR") || d.contains("/android/data/$own/")) return true
    }
    return false
}

/**
 * Baris MediaStore -> [LocalAudioDto] (bagian isi loop `scan`). Judul kosong atau `<unknown>` -> nama berkas tanpa
 * ekstensi terakhir (titik di posisi 0 tidak dihitung ekstensi); artis `<unknown>` -> kosong; `DATE_ADDED` detik -> ms.
 */
fun MediaStoreAudioRow.toLocalAudioDto(): LocalAudioDto {
    val name = displayName
    val resolvedTitle =
        if (title.isEmpty() || title == MEDIA_STORE_UNKNOWN) {
            val dot = name.lastIndexOf('.')
            if (dot > 0) name.substring(0, dot) else name
        } else {
            title
        }
    return LocalAudioDto(
        id = id.toString(),
        title = resolvedTitle,
        artist = if (artist == MEDIA_STORE_UNKNOWN) "" else artist,
        album = album,
        durationMs = durationMs,
        size = size,
        addedAt = dateAddedSeconds * 1000L,
    )
}

/** Isi `scan`: buang berkas milik app sendiri, ubah sisanya. Urutan masukan dipertahankan (JS-lah yang mengurutkan). */
fun scanMediaStoreRows(
    rows: Sequence<MediaStoreAudioRow>,
    packageName: String,
): List<LocalAudioDto> =
    rows
        .filterNot { isOwnMediaFile(it.relativePath, it.data, it.owner, packageName) }
        .map { it.toLocalAudioDto() }
        .toList()
