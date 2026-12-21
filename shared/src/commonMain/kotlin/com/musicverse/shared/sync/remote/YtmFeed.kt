package com.musicverse.shared.sync.remote

import kotlinx.serialization.json.JsonElement

enum class YtmItemKind { Song, Playlist, Album, Artist }

/** [id] = videoId untuk lagu, selain itu browseId (`VL…`, `MPRE…`, `UC…`). */
data class YtmItem(
    val kind: YtmItemKind,
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
)

data class YtmSection(
    val title: String,
    val items: List<YtmItem>,
)

/** Satu kotak Mood/Genre. [params] dipakai membuka `FEmusic_moods_and_genres_category`. [color] ARGB. */
data class YtmCategory(
    val group: String,
    val title: String,
    val params: String,
    val color: Long?,
)

/** Pembaca halaman publik YouTube Music (Beranda, chart, mood & genre). Tidak melempar; yang tak dikenal dilewati. */
object YtmFeedParser {
    /** Rak `musicCarouselShelfRenderer` dan `gridRenderer` berisi item; rak kosong dibuang. */
    fun sections(page: JsonElement): List<YtmSection> {
        val carousels =
            page.collect("musicCarouselShelfRenderer").map {
                section(it.at("header", "musicCarouselShelfBasicHeaderRenderer", "title"), it.at("contents"))
            }
        val grids =
            page.collect("gridRenderer").map {
                section(it.at("header", "gridHeaderRenderer", "title"), it.at("items"))
            }
        return (carousels + grids).filter { it.items.isNotEmpty() }
    }

    fun categories(page: JsonElement): List<YtmCategory> =
        page.collect("gridRenderer").flatMap { grid ->
            val group = text(grid.at("header", "gridHeaderRenderer", "title"))
            grid.at("items").arr().orEmpty().mapNotNull { entry ->
                val button = entry.at("musicNavigationButtonRenderer") ?: return@mapNotNull null
                val title = text(button.at("buttonText"))
                val params = button.at("clickCommand", "browseEndpoint", "params").str()
                if (title.isEmpty() || params == null) return@mapNotNull null
                val color = button.at("solid", "leftStripeColor").toString().toLongOrNull()
                YtmCategory(group, title, params, color)
            }
        }

    private fun section(
        title: JsonElement?,
        contents: JsonElement?,
    ) = YtmSection(
        text(title),
        contents.arr().orEmpty().mapNotNull { entry ->
            entry.at("musicTwoRowItemRenderer")?.let { card(it) }
                ?: entry.at("musicResponsiveListItemRenderer")?.let { row(it) }
        },
    )

    private fun card(c: JsonElement): YtmItem? {
        val title = text(c.at("title"))
        val subtitle = text(c.at("subtitle"))
        val cover = cover(c.at("thumbnailRenderer"))
        val video = c.at("navigationEndpoint", "watchEndpoint", "videoId").str()
        if (video != null) return item(YtmItemKind.Song, video, title, subtitle, cover)
        val id = c.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return null
        return item(kindOf(id) ?: return null, id, title, subtitle, cover)
    }

    private fun row(r: JsonElement): YtmItem? {
        val column = "musicResponsiveListItemFlexColumnRenderer"
        val first = r.at("flexColumns", 0, column, "text")
        val title = text(first)
        val subtitle = text(r.at("flexColumns", 1, column, "text"))
        val cover = cover(r.at("thumbnail"))
        val video = first.at("runs", 0, "navigationEndpoint", "watchEndpoint", "videoId").str()
        if (video != null) return item(YtmItemKind.Song, video, title, subtitle, cover)
        val id = r.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return null
        return item(kindOf(id) ?: return null, id, title, subtitle, cover)
    }

    private fun item(
        kind: YtmItemKind,
        id: String,
        title: String,
        subtitle: String,
        cover: String?,
    ) = if (title.isEmpty()) null else YtmItem(kind, id, title, subtitle, cover)

    private fun kindOf(browseId: String): YtmItemKind? =
        when {
            browseId.startsWith("VL") -> YtmItemKind.Playlist
            browseId.startsWith("MPRE") -> YtmItemKind.Album
            browseId.startsWith("UC") -> YtmItemKind.Artist
            else -> null
        }

    private fun text(node: JsonElement?): String =
        node.at("runs").arr().orEmpty().joinToString("") { it.at("text").str().orEmpty() }.trim()

    private fun cover(node: JsonElement?): String? =
        node.at("musicThumbnailRenderer", "thumbnail", "thumbnails").arr()?.lastOrNull()?.at("url").str()
}
