package com.musicverse.shared.data.storage

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

/** Unduhan SINTETIS untuk tes penyimpanan. [key] juga menjadi ID lagu (invarian [Download]). */
internal fun download(
    key: String,
    title: String = "Judul $key",
    fileName: String = "$key.mp3",
    coverFileName: String? = "$key.jpg",
    bytes: Long = 3_000_000L,
    savedAt: Long = 1_700_000_000_000L,
    tagged: Boolean = true,
): Download =
    Download(
        key = key,
        track = Track(TrackId(key), title, "Artis", "Album", 200, "https://example.test/$key.jpg", null, null),
        fileName = fileName,
        coverFileName = coverFileName,
        bytes = bytes,
        savedAt = savedAt,
        tagged = tagged,
    )
