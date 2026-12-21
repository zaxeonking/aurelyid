package com.musicverse.shared.domain.download.local

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.LocalAudioDto

/** Kegagalan pemindai (padanan kode galat plugin `PERMISSION`/`UNIMPLEMENTED`/`IO`). */
sealed interface LocalScanError {
    /** Izin audio belum diberikan atau dicabut (`PERMISSION`). */
    data object Permission : LocalScanError

    /** Platform atau versi tanpa fitur ini (`UNIMPLEMENTED`). */
    data object Unsupported : LocalScanError

    /** Pembacaan gagal; sesaat, boleh dicoba lagi (`IO`). */
    data object Failed : LocalScanError
}

/**
 * Izin membaca audio perangkat. [isGranted] murni baca; [request] boleh menampilkan dialog sistem (hanya dari tindakan
 * pengguna atau saat pertama kali Unduhan dibuka) dan mengembalikan keadaan izin sesudahnya. Tanpa Activity = false.
 */
interface LocalAudioPermission {
    fun isGranted(): Boolean

    suspend fun request(): Boolean
}

/** Sumber audio perangkat (MediaStore di Android). Hanya MEMBACA. Tidak melempar untuk galat yang diharapkan. */
interface LocalAudioSource {
    /** Semua audio kecuali milik app sendiri; urutan bebas. [LocalScanError.Permission] bila izin belum ada. */
    suspend fun scan(): Outcome<List<LocalAudioDto>, LocalScanError>

    /**
     * Menyiapkan sampul lagu [id] dan mengembalikan lokasinya (jalur berkas yang bisa dimuat pemuat gambar);
     * `Ok(null)` = lagu tidak punya sampul. `Err` = gangguan sesaat (jangan di-cache).
     */
    suspend fun cover(id: String): Outcome<String?, LocalScanError>
}
