package com.musicverse.shared.home

import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView

/** Berapa lagu tampil di daftar ringkas sebelum "Tampilkan semua" (legacy `CHART_PREVIEW`). */
const val CHART_PREVIEW = 6

/** Minimal item agar tata letak Fitur/Majalah dipakai (legacy: `items.length >= 3`). */
const val MIN_ITEMS_FOR_COMPOSED_LAYOUT = 3

/** Isi satu deretan Beranda (legacy `ShelfData`). */
sealed interface ShelfData {
    val size: Int

    data class Playlists(
        val items: List<PlaylistHit>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }

    data class Albums(
        val items: List<NewAlbumHit>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }

    data class Tracks(
        val items: List<Track>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }
}

/** Status satu deretan (legacy `ShelfState`). `Empty` = gagal atau kosong: deretan tidak tampil. */
sealed interface ShelfState {
    data object Idle : ShelfState

    data object Loading : ShelfState

    data object Empty : ShelfState

    data class Ready(
        val data: ShelfData,
    ) : ShelfState
}

/**
 * Memuat isi satu deretan (legacy `useHomeShelf`): rilis baru, playlist chart (hanya yang bersampul), gabungan
 * playlist kata kunci, atau potongan chart lagu (`offset`, `count`; di luar batas = lebih pendek/kosong, seperti
 * `Array.slice`). Tidak melempar; null = gagal atau kosong.
 */
suspend fun HomeFeedService.loadShelf(def: ShelfDef): ShelfData? =
    when (val source = def.source) {
        ShelfSource.Releases -> newReleases()?.takeIf { it.isNotEmpty() }?.let { ShelfData.Albums(it) }
        ShelfSource.ChartPlaylists ->
            chartPlaylists()
                ?.filter { !it.coverUrl.isNullOrEmpty() }
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Playlists(it) }
        is ShelfSource.Playlists ->
            shelfPlaylists(def.id, source.queries, source.perQuery)
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Playlists(it) }
        is ShelfSource.ChartTracks ->
            chartTracks()
                ?.drop(source.offset)
                ?.take(source.count)
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Tracks(it) }
    }

/** Bentuk tampilan yang dipilih untuk deretan yang sudah siap (legacy `HomeShelf`). */
enum class ShelfPresentation { Chart, Feature, Magazine, Row }

/**
 * Chart hanya untuk data lagu; Fitur dan Majalah butuh >= 3 item; selain itu deretan menyamping biasa. Urutan
 * pemeriksaan sama dengan legacy (`asChart`, `asFeature`, `asMagazine`, lalu `asRow`).
 */
fun shelfPresentation(
    layout: ShelfLayout,
    data: ShelfData,
): ShelfPresentation =
    when {
        layout == ShelfLayout.Chart && data is ShelfData.Tracks -> ShelfPresentation.Chart
        layout == ShelfLayout.Feature && data.size >= MIN_ITEMS_FOR_COMPOSED_LAYOUT -> ShelfPresentation.Feature
        layout == ShelfLayout.Magazine && data.size >= MIN_ITEMS_FOR_COMPOSED_LAYOUT -> ShelfPresentation.Magazine
        else -> ShelfPresentation.Row
    }

/** Aksi saat item deretan diketuk. */
sealed interface ShelfAction {
    data class OpenPlaylist(
        val id: String,
        val title: String,
    ) : ShelfAction

    data class OpenAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val coverUrl: String?,
    ) : ShelfAction

    /** Putar [tracks] mulai [index] (daftar deretan jadi antrean). */
    data class PlayTracks(
        val tracks: List<Track>,
        val index: Int,
    ) : ShelfAction
}

/**
 * Tujuan navigasi untuk aksi buka (null untuk [ShelfAction.PlayTracks]). CATATAN: legacy juga membawa `name`,
 * `artist`, `cover` di alamat supaya halaman detail tidak memuat ulang infonya; [AppRoute.Search] belum punya
 * kolom itu, jadi detail (21.5) memuat dari id saja (D21-13).
 */
fun ShelfAction.route(): AppRoute? =
    when (this) {
        is ShelfAction.OpenPlaylist -> AppRoute.Search(SearchView.Playlist, id)
        is ShelfAction.OpenAlbum -> AppRoute.Search(SearchView.Album, id)
        is ShelfAction.PlayTracks -> null
    }

/** Satu item deretan yang tak peduli asalnya (legacy `ShelfItem`). [seed] = bahan warna sampul cadangan. */
data class ShelfItem(
    val key: String,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
    val seed: String,
    val label: String,
    val action: ShelfAction,
)

/** Padanan `items` di `HomeShelf.tsx`: judul, subjudul, benih warna, label aksesibilitas, dan aksi per jenis data. */
fun ShelfData.toItems(): List<ShelfItem> =
    when (this) {
        is ShelfData.Playlists ->
            items.map { p ->
                ShelfItem(
                    key = p.id,
                    title = p.title,
                    subtitle = null,
                    coverUrl = p.coverUrl,
                    seed = p.title,
                    label = "Open playlist ${p.title}",
                    action = ShelfAction.OpenPlaylist(p.id, p.title),
                )
            }
        is ShelfData.Albums ->
            items.map { a ->
                ShelfItem(
                    key = a.id,
                    title = a.title,
                    subtitle = a.artistName,
                    coverUrl = a.coverUrl,
                    seed = "${a.title}${a.artistName}",
                    label = "Open album ${a.title} by ${a.artistName}",
                    action = ShelfAction.OpenAlbum(a.id, a.title, a.artistName, a.coverUrl),
                )
            }
        is ShelfData.Tracks ->
            items.mapIndexed { i, t ->
                ShelfItem(
                    key = t.id.value,
                    title = t.title,
                    subtitle = t.artistText,
                    coverUrl = t.coverUrl,
                    seed = "${t.title}${t.album}",
                    label = trackLabel(t),
                    action = ShelfAction.PlayTracks(items, i),
                )
            }
    }

/** "Play {title} by {artist}" (empty artist = no "by"); song-card label across Home. */
fun trackLabel(track: Track): String =
    "Play ${track.title}" + if (track.artistText.isNotEmpty()) " by ${track.artistText}" else ""

/** Baris daftar chart yang tampil: [CHART_PREVIEW] pertama, atau semua bila [expanded]. */
fun <T> chartRows(
    items: List<T>,
    expanded: Boolean,
): List<T> = if (expanded) items else items.take(CHART_PREVIEW)

/** Teks tombol lebar-penuh di bawah daftar chart; null bila daftar tidak lebih panjang dari pratinjau. */
fun chartToggleLabel(
    total: Int,
    expanded: Boolean,
): String? =
    when {
        total <= CHART_PREVIEW -> null
        expanded -> "Show less"
        else -> "Show all $total songs"
    }
