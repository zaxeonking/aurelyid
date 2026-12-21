package com.musicverse.shared.domain.download.finish

/**
 * Port berkas audio untuk tahap akhir unduhan (Fase 16.5). Semua jalur RELATIF terhadap folder data aplikasi
 * (lihat `DownloadLayout`); implementasi menolak jalur dengan `..` atau awalan `/`. Metode boleh memblokir.
 */
interface AudioFilePort {
    /** Wadah dari isi berkas; null bila bukan audio, tak ada, atau tak terbaca (`inspectDownload`). */
    suspend fun sniff(path: String): AudioContainer?

    /** Ukuran berkas; 0 bila tak ada. */
    suspend fun sizeOf(path: String): Long

    /** Durasi dalam detik menurut pembaca platform; null bila tak terbaca (`probeDuration` = -1). */
    suspend fun probeDurationSeconds(path: String): Double?

    /** Hapus berkas dan catatan `.meta` di sebelahnya (`deletePart`); aman bila tak ada. */
    suspend fun deletePartFiles(path: String)
}

/** Menyimpan sampul (usaha terbaik, `downloadCover`). */
interface CoverPort {
    /**
     * Unduh [url] ke [path]: hanya `http(s)`, maks. 8 MB, minimal 64 byte, harus JPEG/PNG; ditulis lewat berkas
     * sementara lalu diganti atomik. false pada kegagalan apa pun (bukan galat: pakai sampul bawaan).
     */
    suspend fun save(
        url: String,
        path: String,
    ): Boolean
}

/** Salinan publik ke `Music/MusicVerse` (`MediaExporter`). null = berhasil, selain itu pesan galat. */
fun interface PublicCopyPort {
    suspend fun copy(
        path: String,
        displayName: String,
        mime: String,
    ): String?
}

/** Permintaan menyelesaikan satu unduhan (`finalizeDownload`). */
class FinalizeRequest(
    val partPath: String,
    val finalPath: String,
    val container: AudioContainer,
    val tags: AudioTags,
    /** Jalur sampul yang sudah tersimpan, atau null. Sampul >= 8 MB tidak disematkan. */
    val coverPath: String?,
    val metaPath: String?,
    val metaJson: String?,
    /** Nama salinan publik lengkap dengan ekstensi, atau null bila tidak diminta. */
    val exportName: String?,
)

sealed interface FinalizeOutcome {
    /** [tagged] false = wadah tak didukung atau tak aman; bukan kegagalan. */
    data class Done(
        val bytes: Long,
        val tagged: Boolean,
        val exported: Boolean,
        val exportError: String?,
    ) : FinalizeOutcome

    /** Isi bukan audio (diperiksa ulang di dalam finalisasi). */
    data object NotAudio : FinalizeOutcome

    data class Failed(
        val message: String,
    ) : FinalizeOutcome
}

/** Tag + sampul, ganti nama atomik `.part` -> berkas akhir, jurnal metadata, salinan publik. */
fun interface AudioFinalizerPort {
    suspend fun finalize(request: FinalizeRequest): FinalizeOutcome
}
