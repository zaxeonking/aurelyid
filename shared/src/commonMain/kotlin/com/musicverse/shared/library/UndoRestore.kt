package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome

/** Hasil urungkan hapus: [restored] berhasil, [failed] gagal; [firstError] = galat gagal pertama (bila ada). */
data class RestoreResult(
    val restored: Int,
    val failed: Int,
    val firstError: MvError?,
) {
    val complete: Boolean get() = failed == 0 && restored > 0

    /** Gabungan dua pengembalian (hapus campuran Playlist saya + Koleksi dalam satu Urungkan). */
    operator fun plus(other: RestoreResult): RestoreResult =
        RestoreResult(restored + other.restored, failed + other.failed, firstError ?: other.firstError)
}

/**
 * Mengembalikan playlist yang baru dihapus (tombol "Urungkan"), baik Koleksi (`upsert`) maupun Playlist saya
 * (`restore`). Pengembalian meletakkan entri di DEPAN, jadi [items] dipulihkan dari belakang supaya urutan semula
 * terjaga. Satu kegagalan tidak menghentikan sisanya (D22-5).
 */
suspend fun <T> restoreDeleted(
    items: List<T>,
    restore: suspend (T) -> AppResult<*>,
): RestoreResult {
    var restored = 0
    var failed = 0
    var firstError: MvError? = null
    for (item in items.asReversed()) {
        when (val r = restore(item)) {
            is Outcome.Ok -> restored++
            is Outcome.Err -> {
                failed++
                if (firstError == null) firstError = r.error
            }
        }
    }
    return RestoreResult(restored, failed, firstError)
}

/**
 * Pesan setelah urungkan (PAR-LIB-04, PAR-MYPL-07): semua kembali = "N playlist dikembalikan" (satu playlist menyebut
 * nama); ada yang gagal = satu playlist menampilkan teks galatnya, banyak = "Sebagian playlist tidak bisa dikembalikan".
 */
fun restoreNotice(
    names: List<String>,
    result: RestoreResult,
): LibraryNotice =
    when {
        result.complete && names.size == 1 -> LibraryNotice.PlaylistRestored(names[0])
        result.complete -> LibraryNotice.PlaylistsRestored(result.restored)
        names.size == 1 -> result.firstError?.let(::noticeForError) ?: LibraryNotice.Generic
        else -> LibraryNotice.RestoreIncomplete
    }
