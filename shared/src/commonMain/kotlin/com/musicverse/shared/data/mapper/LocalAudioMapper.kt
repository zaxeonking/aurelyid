package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.LocalAudioDto
import com.musicverse.shared.domain.download.DEFAULT_LOCAL_TITLE
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.track.isValidLocalId

/**
 * Padanan `parseTrack` di `native/localMusic.ts` untuk baris yang sudah bertipe. Dibuang bila id bukan 1-18 angka
 * atau durasi <= 0. Judul kosong -> [DEFAULT_LOCAL_TITLE] (judul berisi spasi saja dipertahankan, seperti legacy);
 * artis/album null -> kosong; ukuran dan waktu tambah negatif -> 0. `durationSeconds` = lantai `durationMs / 1000`,
 * null bila < 1 detik atau di luar `Int` (D1).
 */
fun LocalAudioDto.toLocalTrack(): LocalTrack? {
    if (!isValidLocalId(id)) return null
    if (durationMs <= 0L) return null
    return LocalTrack(
        id = id,
        title = title.orEmpty().ifEmpty { DEFAULT_LOCAL_TITLE },
        artistText = artist.orEmpty(),
        album = album.orEmpty(),
        durationSeconds = (durationMs / 1000L).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt(),
        bytes = size.coerceAtLeast(0L),
        addedAt = addedAt.coerceAtLeast(0L),
    )
}

/** Baris tak valid dibuang diam-diam (legacy). Urutan masukan dipertahankan; pengurutan = `sortLocalTracks`. */
fun mapLocalAudio(rows: List<LocalAudioDto>): List<LocalTrack> = rows.mapNotNull { it.toLocalTrack() }
