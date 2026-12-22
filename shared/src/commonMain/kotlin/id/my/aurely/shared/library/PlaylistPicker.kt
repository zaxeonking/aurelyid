package id.my.aurely.shared.library

import id.my.aurely.shared.domain.playlist.LIKED_PODCASTS_ID
import id.my.aurely.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import id.my.aurely.shared.domain.playlist.TransferResult
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.track.Track

enum class PickerBlock {
    None,

    AlreadyHas,

    Full,
}

data class PickerRow(
    val playlist: UserPlaylist,
    val present: Int,
    val wanted: Int,
    val block: PickerBlock,
) {
    val enabled: Boolean get() = block == PickerBlock.None
}

private fun List<UserPlaylist>.offeredFor(tracks: List<Track>): List<UserPlaylist> {
    val onlyEpisodes = tracks.isNotEmpty() && tracks.all { isPodcastEpisodeTrack(it) }
    return if (onlyEpisodes) this else filter { it.id != LIKED_PODCASTS_ID }
}

private fun distinctIdentities(tracks: List<Track>): List<String> = tracks.map { trackIdentity(it) }.distinct()

private fun presentCount(
    playlist: UserPlaylist,
    identities: List<String>,
): Int {
    val known = playlist.tracks.mapTo(HashSet()) { trackIdentity(it) }
    return identities.count { it in known }
}

fun addPickerRows(
    playlists: List<UserPlaylist>,
    tracks: List<Track>,
): List<PickerRow> {
    val identities = distinctIdentities(tracks)
    return arrangeUserPlaylists(playlists.offeredFor(tracks)).map { p ->
        val present = presentCount(p, identities)
        val block =
            when {
                identities.isNotEmpty() && present == identities.size -> PickerBlock.AlreadyHas
                p.tracks.size >= MAX_USER_PLAYLIST_TRACKS -> PickerBlock.Full
                else -> PickerBlock.None
            }
        PickerRow(p, present, identities.size, block)
    }
}

fun transferPickerRows(
    playlists: List<UserPlaylist>,
    fromId: String,
    wanted: List<Track>,
): List<PickerRow> {
    val identities = distinctIdentities(wanted)
    return arrangeUserPlaylists(playlists.filter { it.id != fromId }.offeredFor(wanted)).map { p ->
        val present = presentCount(p, identities)
        val block = if (p.tracks.size >= MAX_USER_PLAYLIST_TRACKS && present == 0) PickerBlock.Full else PickerBlock.None
        PickerRow(p, present, identities.size, block)
    }
}

fun transferWanted(
    from: UserPlaylist,
    trackIds: Set<String>?,
): List<Track> = if (trackIds == null) from.tracks else from.tracks.filter { it.id.value in trackIds }

enum class TransferTone {
    Done,

    NoRoom,

    AllDuplicates,
}

fun transferTone(result: TransferResult): TransferTone =
    when {
        result.added > 0 -> TransferTone.Done
        result.kept > 0 -> TransferTone.NoRoom
        else -> TransferTone.AllDuplicates
    }
