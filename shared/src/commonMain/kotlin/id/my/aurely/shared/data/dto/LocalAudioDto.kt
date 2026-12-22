package id.my.aurely.shared.data.dto

data class LocalAudioDto(
    val id: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val size: Long,
    val addedAt: Long,
)
