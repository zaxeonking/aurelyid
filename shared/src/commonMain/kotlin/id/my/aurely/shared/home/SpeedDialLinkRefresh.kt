package id.my.aurely.shared.home

import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.domain.catalog.Album
import id.my.aurely.shared.search.ArtistSearchSource
import id.my.aurely.shared.search.artistNameKey
import kotlinx.coroutines.CancellationException

const val SPEED_DIAL_LINK_REFRESH_TTL_MS = 86_400_000L

data class LinkMeta(
    val title: String? = null,
    val subtitle: String? = null,
    val coverUrl: String? = null,
)

data class LocalLinkData(
    val mine: Map<String, LinkMeta> = emptyMap(),
    val saved: Map<String, LinkMeta> = emptyMap(),
)

interface LinkMetaSource {
    suspend fun playlist(id: String): LinkMeta?

    suspend fun album(link: PinnedLink): LinkMeta?

    suspend fun artist(name: String): LinkMeta?
}

fun mergeLinkMeta(
    old: PinnedLink,
    fresh: LinkMeta?,
): PinnedLink {
    if (fresh == null) return old
    return old.copy(
        title = fresh.title?.trim()?.takeIf { it.isNotEmpty() } ?: old.title,
        subtitle = fresh.subtitle?.trim()?.takeIf { it.isNotEmpty() } ?: old.subtitle,
        coverUrl = fresh.coverUrl?.takeIf { isHttpUrl(it) } ?: old.coverUrl,
    )
}

private fun isHttpUrl(url: String) = url.startsWith("https://") || url.startsWith("http://")

class SpeedDialLinkRefresher(
    private val links: SpeedDialLinks,
    private val source: LinkMetaSource?,
    private val ttlMs: Long = SPEED_DIAL_LINK_REFRESH_TTL_MS,
) {
    suspend fun refreshLocal(local: LocalLinkData): Int {
        links.restore()
        val updated = HashMap<String, PinnedLink>()
        for (link in links.links.value) {
            val meta =
                when (link.kind) {
                    LinkKind.Mine -> local.mine[link.id]
                    LinkKind.Saved -> local.saved[link.id]
                    else -> null
                } ?: continue
            val merged = mergeLinkMeta(link, meta)
            if (merged != link) updated[link.key] = merged
        }
        return if (updated.isEmpty()) 0 else links.applyRefresh(updated)
    }

    suspend fun refreshRemote(now: Long): Int {
        val src = source ?: return 0
        links.restore()
        val times = links.readRefreshTimes().toMutableMap()
        val updated = HashMap<String, PinnedLink>()
        var timesChanged = false
        for (link in links.links.value) {
            if (link.kind != LinkKind.Artist && link.kind != LinkKind.Album && link.kind != LinkKind.Playlist) continue
            val last = times[link.key]
            val fresh = last != null && now - last in 0 until ttlMs
            if (fresh && !link.coverUrl.isNullOrBlank()) continue
            val meta =
                try {
                    when (link.kind) {
                        LinkKind.Artist -> src.artist(link.id)
                        LinkKind.Album -> src.album(link)
                        else -> src.playlist(link.id)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: continue
            times[link.key] = now
            timesChanged = true
            val merged = mergeLinkMeta(link, meta)
            if (merged != link) updated[link.key] = merged
        }
        val changed = if (updated.isEmpty()) 0 else links.applyRefresh(updated)
        if (timesChanged) links.writeRefreshTimes(times)
        return changed
    }
}

class DeezerLinkMetaSource(
    private val service: HomeFeedService,
    private val artists: ArtistSearchSource,
) : LinkMetaSource {
    override suspend fun playlist(id: String): LinkMeta? {
        val hit = service.playlistDetail(id)?.playlist ?: return null
        return LinkMeta(title = hit.title, subtitle = hit.createdBy, coverUrl = hit.coverUrl)
    }

    override suspend fun album(link: PinnedLink): LinkMeta? {
        val probe = Album(link.id, link.title, link.coverUrl, null, "Album", false)
        val tracks = artists.albumSongs(probe, link.subtitle.orEmpty()).getOrNull().orEmpty()
        val first = tracks.firstOrNull() ?: return null
        return LinkMeta(
            title = first.album,
            subtitle = first.artistText,
            coverUrl = tracks.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) },
        )
    }

    override suspend fun artist(name: String): LinkMeta? {
        val key = artistNameKey(name)
        if (key.isEmpty()) return null
        val hit = artists.searchArtists(name).getOrNull().orEmpty().firstOrNull { artistNameKey(it.name) == key } ?: return null
        return LinkMeta(title = hit.name, coverUrl = hit.pictureUrl)
    }
}
