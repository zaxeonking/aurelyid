package id.my.aurely.shared.domain.audio

data class PlaybackMetadata(
    val title: String,
    val artistText: String,
    val album: String,
    val durationSeconds: Int?,
    val year: Int?,
    val coverUrl: String?,
    val spotifyUrl: String?,
)
