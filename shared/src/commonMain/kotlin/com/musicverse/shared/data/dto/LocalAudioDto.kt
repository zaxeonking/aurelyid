package com.musicverse.shared.data.dto

/**
 * Satu baris hasil pemindaian audio perangkat (legacy `NativeLocalAudio`). Berbeda dari DTO lain, ini BUKAN
 * `JsonElement`: di Kotlin pemindai platform (MediaStore di Android) mengisinya langsung bertipe, jadi bentuk
 * bertipe-salah dari jembatan Capacitor tidak ada lagi. Aturan penyaringan tetap di mapper.
 *
 * [id] sudah berupa teks (id MediaStore `Long` -> `toString()`); [title]/[artist]/[album] boleh null.
 * [durationMs] dan [size] satuan milidetik dan byte; [addedAt] epoch ms.
 */
data class LocalAudioDto(
    val id: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val size: Long,
    val addedAt: Long,
)
