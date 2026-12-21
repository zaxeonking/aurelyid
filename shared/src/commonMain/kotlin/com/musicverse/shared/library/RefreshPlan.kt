package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl

/** Awalan tautan playlist Spotify yang dibentuk dari [UserPlaylist.sourceId]. */
const val SPOTIFY_PLAYLIST_URL_PREFIX = "https://open.spotify.com/playlist/"

/**
 * Sumber "Segarkan dari Spotify" untuk playlist [playlist] (PAR-MYPL-09): `sourceId` (ID playlist Spotify asal yang
 * dicatat oleh "Unduh semua") dijadikan tautan lalu divalidasi. Null bila playlist tidak punya sumber, ID-nya tidak
 * lolos validasi, atau ini "Lagu Disukai" (bawaan, tidak punya sumber).
 */
fun refreshSourceOf(playlist: UserPlaylist): PlaylistUrlValidation.Valid? {
    if (isBuiltInPlaylistId(playlist.id)) return null
    val source = playlist.sourceId?.trimJs()?.takeIf { it.isNotEmpty() } ?: return null
    val valid = validateSpotifyPlaylistUrl(SPOTIFY_PLAYLIST_URL_PREFIX + source) as? PlaylistUrlValidation.Valid
    return valid?.takeIf { it.playlistId == source }
}

/**
 * Rencana segarkan: [fresh] = lagu dari Spotify yang belum ada di playlist (identitas sama dengan [trackIdentity],
 * urutan Spotify dipertahankan, ganda di Spotify dibuang). [totalOnSpotify] = jumlah lagu yang dikembalikan Spotify
 * (**[?]** D22-17: legacy bisa menghitung setelah dedup).
 */
data class RefreshPlan(
    val fresh: List<Track>,
    val totalOnSpotify: Int,
)

fun planRefresh(
    existing: List<Track>,
    fetched: List<Track>,
): RefreshPlan {
    val known = HashSet<String>()
    for (track in existing) known.add(trackIdentity(track))
    val fresh = ArrayList<Track>()
    for (track in fetched) {
        if (known.add(trackIdentity(track))) fresh.add(track)
    }
    return RefreshPlan(fresh = fresh, totalOnSpotify = fetched.size)
}

/**
 * Pesan setelah segarkan. Tidak ada lagu baru, atau semuanya ditolak repositori sebagai ganda (`added` = 0), dihitung
 * "sudah yang terbaru". Lagu yang terlewat karena batas 1.000 tidak dilaporkan terpisah (D22-18 **[?]**).
 */
fun refreshNotice(
    plan: RefreshPlan,
    result: BulkAddResult?,
): LibraryNotice {
    val added = if (plan.fresh.isEmpty()) 0 else result?.added ?: 0
    return if (added > 0) LibraryNotice.RefreshAdded(added) else LibraryNotice.RefreshUpToDate(plan.totalOnSpotify)
}

/**
 * Galat saat segarkan. Galat penyimpanan memakai teksnya sendiri; pembatalan = null (tidak ada pesan); selain itu
 * "Server sedang bermasalah. Coba lagi." (PAR-MYPL-09).
 */
fun refreshErrorNotice(error: MvError): LibraryNotice? =
    when (error) {
        MvError.Cancelled -> null
        is MvError.Storage -> LibraryNotice.Failure(error.error)
        else -> LibraryNotice.ServerProblem
    }

/**
 * Menjalankan "Segarkan dari Spotify": ambil playlist sumber, tambahkan hanya lagu yang belum ada. Port berupa fungsi
 * supaya bisa dites tanpa jaringan atau basis data. Tidak pernah melempar kecuali pembatalan coroutine.
 */
class PlaylistRefresher(
    private val fetch: suspend (PlaylistUrlValidation.Valid) -> AppResult<RemotePlaylist>,
    private val add: suspend (playlistId: String, tracks: List<Track>) -> AppResult<BulkAddResult>,
    /** Opsional: isi sampul lagu yang SUDAH ada di playlist tetapi sampulnya kosong (identitas -> URL sampul). */
    private val fillCovers: (suspend (playlistId: String, covers: Map<String, String>) -> Unit)? = null,
) {
    /** Null = dibatalkan (tampilan tidak menampilkan apa pun). */
    suspend fun refresh(playlist: UserPlaylist): LibraryNotice? {
        val source = refreshSourceOf(playlist) ?: return LibraryNotice.Generic
        val remote =
            when (val fetched = fetch(source)) {
                is Outcome.Err -> return refreshErrorNotice(fetched.error)
                is Outcome.Ok -> fetched.value
            }
        fillCovers?.let { fill ->
            val have = playlist.tracks.filter { it.coverUrl.isNullOrBlank() }.mapTo(HashSet()) { trackIdentity(it) }
            if (have.isNotEmpty()) {
                val covers = HashMap<String, String>()
                for (t in remote.tracks) {
                    val url = t.coverUrl
                    val key = trackIdentity(t)
                    if (!url.isNullOrBlank() && key in have) covers[key] = url
                }
                if (covers.isNotEmpty()) fill(playlist.id, covers)
            }
        }
        val plan = planRefresh(playlist.tracks, remote.tracks)
        if (plan.fresh.isEmpty()) return refreshNotice(plan, null)
        return when (val added = add(playlist.id, plan.fresh)) {
            is Outcome.Err -> refreshErrorNotice(added.error)
            is Outcome.Ok -> refreshNotice(plan, added.value)
        }
    }
}
