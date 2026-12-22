package id.my.aurely.shared.domain.track

import kotlin.jvm.JvmInline

@JvmInline
value class TrackId(
    val value: String,
)

data class Track(
    val id: TrackId,
    val title: String,
    val artistText: String,
    val album: String,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val externalUrl: String?,
    val isrc: String?,
)
