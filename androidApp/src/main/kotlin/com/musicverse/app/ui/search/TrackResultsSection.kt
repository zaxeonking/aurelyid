package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.mvIconFx
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import com.musicverse.app.designsystem.mvFadeEdges
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvSpin
import com.musicverse.app.designsystem.mvAnimatedFloat
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.image.SoftBackdrop
import com.musicverse.shared.search.filterSearchIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.formatDuration
import com.musicverse.shared.search.ImportInput
import com.musicverse.shared.search.SearchState
import com.musicverse.shared.search.classifyImportInput
import com.musicverse.shared.search.SearchStatus
import com.musicverse.shared.search.buildSearchIndex
import com.musicverse.shared.search.userMessage

/**
 * Hasil mode Lagu (legacy `PlaylistView`): memuat = kerangka; galat = judul + pesan + "Coba lagi" bila boleh;
 * berhasil = judul playlist/hasil, jumlah lagu, Putar semua/Acak, lagu, lalu "Terkait" (hanya hasil cari judul).
 *
 * Playlist dari tautan menampilkan panel ketersediaan di bawah Putar semua/Simpan (PAR-LIB-07).
 * Belum: mencampur ke antrean (PAR-SRCH-09), tambah otomatis (PAR-SRCH-08), menu lagu.
 */
fun LazyListScope.trackResultsItems(
    state: SearchState<RemotePlaylist>,
    env: SearchEnv,
    onRetry: () -> Unit,
    /** Panel ketersediaan (PAR-LIB-07); null = tidak ada (hasil cari judul). */
    availability: (@Composable () -> Unit)? = null,
    /** Lagu terkunci selama cek ketersediaan berjalan (hanya baris playlist, bukan "Terkait"). */
    locked: (com.musicverse.shared.domain.track.Track) -> Boolean = { false },
    /** Putar semua/Acak dikunci selama cek ketersediaan berjalan. */
    playAllLocked: Boolean = false,
    /** "Tambah/Perbarui playlist" (PAR-SRCH-07; hanya playlist dari tautan); null = tidak ada. */
    onAddAsPlaylist: (() -> Unit)? = null,
    /** True bila playlist ini sudah ada di library: tombol tampil ✓ tetap dan ketukan berikutnya = [onRemoveAsPlaylist]. */
    addedAsPlaylist: Boolean = false,
    /** Ketuk ✓ pada playlist dari tautan: hapus playlist itu dari library; null = tidak ada. */
    onRemoveAsPlaylist: (() -> Unit)? = null,
    /** "Tambah ke antrean" (PAR-SRCH-09; hanya hasil cari judul/tautan lagu); null = tidak ada. */
    onAddToQueue: (() -> Boolean)? = null,
    /** "Tambah ke playlist" (hasil cari judul/tautan lagu): pilih playlist yang sudah ada (atau buat baru) untuk lagu hasil; null = tidak ada. */
    onAddToPlaylist: (() -> Unit)? = null,
    /** True bila lagu hasil sudah ada di Playlist saya: tombol tampil ✓ tetap dan ketukan berikutnya = [onRemoveFromPlaylist]. */
    addedToPlaylist: Boolean = false,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    /** "Muat ulang": mengulang permintaan yang sama; null = tidak ada. */
    onReload: (() -> Unit)? = null,
    /** Muat ulang sedang berjalan: hasil lama tetap tampil, ikon Muat ulang berputar sampai selesai. */
    reloading: Boolean = false,
    /** Kata saring daftar lagu hasil (kolom \"Cari judul, artis, atau album\"). */
    filter: String = "",
    onFilterChange: (String) -> Unit = {},
    /** Tombol silang di header: tutup playlist ini (kembali ke jelajah); null = tidak ada. */
    onClose: (() -> Unit)? = null,
) {
    val actions = ResultActions(onAddAsPlaylist, addedAsPlaylist, onRemoveAsPlaylist, onAddToQueue, onAddToPlaylist, addedToPlaylist, onRemoveFromPlaylist, onReload, reloading, onClose)
    when (state.status) {
        SearchStatus.Idle -> Unit
        SearchStatus.Loading ->
            // Muat ulang: hasil lama tetap tampil (tombol Muat ulang berputar); pencarian baru = kerangka seperti biasa.
            if (reloading && state.result != null) {
                resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
            } else {
                item(key = "results:loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
            }
        SearchStatus.Error ->
            if (state.result != null) {
                // Legacy `PlaylistView`: galat + hasil lama = pesan di atas hasil ("Playlist sebelumnya tetap ditampilkan.").
                item(key = "results:error-kept") { Box(mvItem()) {
                    BasicText(
                        "${state.failure?.userMessage().orEmpty()} " + stringResource(R.string.search_error_kept),
                        style = MvTheme.type.body.copy(color = MvTheme.colors.danger),
                        modifier = Modifier.padding(horizontal = env.gutter).padding(bottom = 12.dp),
                    )
                 }}
                resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
            } else item(key = "results:error") { Box(mvItem()) {
                MvEmptyState(
                    icon = SearchIcons.CloudOff,
                    title = state.errorTitle.orEmpty(),
                    description = state.failure?.userMessage(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = env.gutter),
                    action =
                        if (state.failure?.canRetry == true) {
                            @Composable {
                                MvButton(
                                    text = stringResource(R.string.search_retry),
                                    onClick = onRetry,
                                    variant = MvButtonVariant.Secondary,
                                )
                            }
                        } else {
                            null
                        },
                )
             }}
        SearchStatus.Success -> resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
    }
}

/** Aksi tambahan baris tombol hasil (legacy `PlaylistHeader`); null = tombol tidak tampil. */
private class ResultActions(
    val onAddAsPlaylist: (() -> Unit)?,
    val addedAsPlaylist: Boolean,
    val onRemoveAsPlaylist: (() -> Unit)?,
    /** Mengembalikan true bila lagu benar-benar masuk antrean (bukan duplikat/ditolak): hanya itu yang memunculkan ✓. */
    val onAddToQueue: (() -> Boolean)?,
    val onAddToPlaylist: (() -> Unit)?,
    val addedToPlaylist: Boolean,
    val onRemoveFromPlaylist: (() -> Unit)?,
    val onReload: (() -> Unit)?,
    val reloading: Boolean,
    val onClose: (() -> Unit)?,
)

/** Isi hasil (judul, aksi, lagu, "Terkait"); dipakai status berhasil dan status galat dengan hasil lama. */
private fun LazyListScope.resultBodyItems(
    state: SearchState<RemotePlaylist>,
    env: SearchEnv,
    availability: (@Composable () -> Unit)?,
    locked: (com.musicverse.shared.domain.track.Track) -> Boolean,
    playAllLocked: Boolean,
    actions: ResultActions,
    filter: String,
    onFilterChange: (String) -> Unit,
) {
    val playlist = state.result ?: return
    item(key = "results:header") { Box(mvItem()) {
        ResultHero(playlist, env, enabled = !playAllLocked, actions = actions)
     }}
    if (playlist.tracks.isNotEmpty()) {
        if (availability != null) item(key = "results:availability") { Box(mvItem()) { availability()  }}
        item(key = "results:filter") { Box(mvItem()) {
            FilterField(
                value = filter,
                onValueChange = onFilterChange,
                placeholder = stringResource(R.string.search_result_filter_hint),
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 24.dp, bottom = 8.dp),
            )
         }}
        val shown = filterSearchIndex(buildSearchIndex(playlist.tracks, includeAlbum = true), filter)
        if (shown.isEmpty()) {
            item(key = "results:nomatch") { Box(mvItem()) {
                BasicText(
                    stringResource(R.string.search_no_match),
                    style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                    modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
                )
             }}
        } else {
            trackItems("results", shown, playlist.tracks, env, locked)
        }
    }
    if (state.related.isNotEmpty()) {
        item(key = "results:related-header") { Box(mvItem()) {
            MvSectionHeader(
                title = stringResource(R.string.search_related_title),
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 16.dp),
            )
         }}
        trackItems("related", buildSearchIndex(state.related, includeAlbum = false), state.related, env)
    }
}

/**
 * Header playlist: latar dari sampul yang diperbesar dan digelapkan (memudar ke warna latar), sampul mosaik membulat
 * dengan bayangan di tengah, judul + info, lalu tombol putar BULAT + aksi bulat. Tanpa tombol ubah sampul (sampul mosaik dibuat otomatis dari lagu).
 */
@Composable
private fun ResultHero(
    playlist: RemotePlaylist,
    env: SearchEnv,
    enabled: Boolean,
    actions: ResultActions,
) {
    val c = MvTheme.colors
    val single = playlist.kind == PlaylistKind.SearchResult && classifyImportInput(playlist.url) is ImportInput.Track
    val first = playlist.tracks.firstOrNull()
    // Sampul tiap lagu (bukan sampul playlist). Lagu satuan / tanpa sampul lagu: satu gambar penuh.
    val urls =
        remember(playlist) {
            val own = playlist.tracks.mapNotNull { t -> t.coverUrl?.takeIf { it.isNotBlank() } }.distinct().take(4)
            when {
                single -> listOfNotNull(own.firstOrNull() ?: playlist.coverUrl?.takeIf { it.isNotBlank() })
                own.isNotEmpty() -> own
                else -> listOfNotNull(playlist.coverUrl?.takeIf { it.isNotBlank() })
            }
        }
    val count = stringResource(R.string.search_song_count, playlist.tracks.size)
    val totalSeconds = playlist.tracks.sumOf { it.durationSeconds ?: 0 }
    val subtitle =
        when {
            single && first != null ->
                listOfNotNull(
                    first.artistText.takeIf { it.isNotBlank() },
                    first.album.takeIf { it.isNotBlank() },
                    first.durationSeconds?.let { formatDuration(it.toDouble()) },
                ).joinToString(" · ")
            else -> {
                val author = playlist.author?.takeIf { it.isNotEmpty() && playlist.kind == PlaylistKind.Remote }
                listOfNotNull(
                    author,
                    count,
                    totalSeconds.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
                ).joinToString(" · ")
            }
        }
    val hasPicture = urls.isNotEmpty()
    val coverShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth()) {
        // Latar: sampul pertama diperbesar + digelapkan, memudar ke warna latar di bawah (tanpa sambungan keras).
        // Tepi atas dipudarkan + gambar diburamkan supaya menyatu dengan halaman (tanpa garis potong keras).
        Box(Modifier.matchParentSize().clipToBounds().mvFadeEdges(top = 160.dp)) {
            if (hasPicture) {
                // Kabut murah (gambar 32 px direntangkan) menggantikan Modifier.blur(28.dp): RenderEffect dihitung ulang tiap frame gulir.
                SoftBackdrop(
                    urls.first(),
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.5f
                            scaleY = 1.5f
                            alpha = 0.5f
                        },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to c.bg.copy(alpha = 0.15f),
                            0.55f to c.bg.copy(alpha = 0.7f),
                            1f to c.bg,
                        ),
                    ),
            )
        }
        Column(Modifier.fillMaxWidth()) {
            // Sampul utama di tengah: sudut membulat + bayangan; 2x2 dengan celah tipis bila lagu banyak.
            Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxWidth(0.64f)
                        .widthIn(max = 300.dp)
                        .aspectRatio(1f)
                        .shadow(24.dp, coverShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(coverShape)
                        .background(c.card),
                ) {
                    CoverMosaic(urls, playlist.title, Modifier.fillMaxSize(), gap = 2.dp)
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = env.gutter)
                    .padding(top = 20.dp),
            ) {
                BasicText(
                    stringResource(if (single) R.string.search_result_kind_song else R.string.search_result_kind),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                )
                BasicText(
                    playlist.title,
                    style = MvTheme.type.pageTitle.copy(color = c.ink),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                BasicText(
                    subtitle,
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        if (playlist.tracks.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = env.gutter).padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroRoundButton(
                    MvIcons.Play,
                    stringResource(R.string.search_play_all),
                    { env.playTracks(playlist.tracks, 0) },
                    size = 56.dp,
                    iconSize = 24.dp,
                    container = c.ink,
                    tint = c.bg,
                    enabled = enabled,
                )
                // Legacy: hasil cari (lagu satuan) TIDAK membuat playlist sumber; hanya tautan playlist yang punya tombol ini.
                if (actions.onAddAsPlaylist != null && playlist.kind != PlaylistKind.SearchResult) {
                    // ✓ menetap selama playlist ini sudah ada di library (juga saat dicari ulang); ketuk ✓ = hapus dari library
                    // dan ikon kembali ke semula. Belum ada di library: ketuk = tambahkan.
                    val inLibrary = actions.addedAsPlaylist && actions.onRemoveAsPlaylist != null
                    HeroRoundButton(
                        SearchIcons.ListPlus,
                        stringResource(if (inLibrary) R.string.search_remove_playlist else R.string.search_add_playlist),
                        if (inLibrary) actions.onRemoveAsPlaylist!! else actions.onAddAsPlaylist,
                        done = inLibrary,
                    )
                }
                // Playlist hasil tempel tautan yang sudah ada di Koleksi bisa disematkan ke Speed dial (dibuka lagi dari
                // data Koleksi, jadi tombolnya baru ada setelah ✓ tersimpan). ✓ = sedang tersemat; ketuk = lepas.
                if (playlist.kind == PlaylistKind.Remote && actions.addedAsPlaylist) {
                    val pin =
                        com.musicverse.app.ui.rememberLinkPin(
                            com.musicverse.shared.home.PinnedLink(
                                com.musicverse.shared.home.LinkKind.Saved,
                                playlist.id,
                                playlist.title,
                                playlist.author,
                                playlist.coverUrl,
                            ),
                        )
                    if (pin != null) {
                        HeroRoundButton(
                            MvIcons.Pin,
                            stringResource(if (pin.pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
                            pin.toggle,
                            done = pin.pinned,
                        )
                    }
                }
                // Legacy: antrean = ikon `ListEnd`, tambah ke playlist = ikon `ListPlus` (membuka pemilih playlist).
                if (actions.onAddToQueue != null && playlist.kind == PlaylistKind.SearchResult) {
                    // Berhasil masuk antrean: ikon berubah ✓ sebentar, lalu kembali. Duplikat/ditolak: tidak ada ✓ (toast saja).
                    val flash = rememberHeroFlash()
                    HeroRoundButton(
                        SearchIcons.ListEnd,
                        stringResource(R.string.search_add_queue),
                        { if (actions.onAddToQueue.invoke()) flash.fire() },
                        done = flash.on,
                    )
                }
                if (actions.onAddToPlaylist != null && playlist.kind == PlaylistKind.SearchResult) {
                    // Hasil cari = tombol ✓ yang menetap: berhasil masuk playlist -> ✓; ketuk ✓ -> keluar dari playlist -> ikon semula.
                    val inPlaylist = actions.addedToPlaylist && actions.onRemoveFromPlaylist != null
                    HeroRoundButton(
                        SearchIcons.ListPlus,
                        stringResource(if (inPlaylist) R.string.search_remove_playlist else R.string.search_add_playlist),
                        if (inPlaylist) actions.onRemoveFromPlaylist!! else actions.onAddToPlaylist,
                        done = inPlaylist,
                    )
                }
                if (actions.onReload != null) {
                    HeroRoundButton(
                        SearchIcons.Refresh,
                        stringResource(R.string.search_reload),
                        { if (!actions.reloading) actions.onReload.invoke() },
                        spinning = actions.reloading,
                    )
                }
            }
        }
        }
        actions.onClose?.let { close ->
            HeroRoundButton(
                MvIcons.Close,
                stringResource(R.string.action_close),
                close,
                size = 44.dp,
                iconSize = 22.dp,
                container = c.bg.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = env.gutter),
            )
        }
    }
}

/** Mosaik sampul: 1 = penuh, 2 = dua kolom, 3 = kiri tinggi + dua kanan, 4+ = 2x2. [gap] = celah antar sampul. */
@Composable
internal fun CoverMosaic(
    urls: List<String>,
    seed: String,
    modifier: Modifier = Modifier,
    gap: Dp = 0.dp,
) {
    val space = Arrangement.spacedBy(gap)
    when {
        urls.size >= 4 ->
            Column(modifier, verticalArrangement = space) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[1], seed + 1) }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[2], seed + 2) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[3], seed + 3) }
                }
            }
        urls.size == 3 ->
            Row(modifier, horizontalArrangement = space) {
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { CoverImage(urls[1], seed + 1) }
                    Box(Modifier.weight(1f).fillMaxWidth()) { CoverImage(urls[2], seed + 2) }
                }
            }
        urls.size == 2 ->
            Row(modifier, horizontalArrangement = space) {
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[1], seed + 1) }
            }
        else -> Box(modifier) { CoverImage(urls.firstOrNull(), seed) }
    }
}

/** Pemicu ✓ sementara: [on] true selama [HOLD_MS] setelah [fire] dipanggil (dipanggil ulang = hitung ulang dari awal). */
internal class HeroFlash(
    val on: Boolean,
    val fire: () -> Unit,
)

private const val HERO_FLASH_HOLD_MS = 1400L

@Composable
internal fun rememberHeroFlash(): HeroFlash {
    var token by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(token) {
        if (token > 0) {
            on = true
            delay(HERO_FLASH_HOLD_MS)
            on = false
        }
    }
    return remember(on) { HeroFlash(on) { token++ } }
}

/** ✓ sementara setiap [value] naik dari false ke true (mis. status "sudah jadi playlist" berubah); awal komposisi tidak dihitung. */
@Composable
internal fun rememberFlashOnRise(value: Boolean): Boolean {
    val flash = rememberHeroFlash()
    var previous by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value && !previous) flash.fire()
        previous = value
    }
    return flash.on
}

/**
 * Tombol bulat kartu hasil. [done] = ikon [icon] mengecil-memudar jadi ✓ aksen (dan wadah ikut beraksen), `false` = kembali
 * ke ikon semula; keduanya beranimasi halus dan mengikuti pengaturan gerak.
 */
@Composable
internal fun HeroRoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    container: Color = MvTheme.colors.veil(0.08f),
    tint: Color = MvTheme.colors.ink,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    done: Boolean = false,
    /** Ikon berputar selama true (muat ulang berjalan); selesai = putaran dituntaskan. */
    spinning: Boolean = false,
    /** Gerak ikon saat diketuk; null = otomatis menurut ikon. */
    fx: com.musicverse.app.designsystem.MvIconFx? = null,
) {
    val source = remember { MutableInteractionSource() }
    var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val c = MvTheme.colors
    val progress by mvAnimatedFloat(if (done) 1f else 0f, "heroDone", durationMs = 260)
    val shownContainer by mvAnimatedColor(if (done) c.accent.copy(alpha = 0.22f) else container, "heroContainer")
    val shownTint by mvAnimatedColor(if (done) c.accent else tint, "heroTint")
    Box(
        modifier
            .mvPressScale(source, pressedScale = 0.92f)
            .size(size)
            .clip(CircleShape)
            .background(shownContainer, CircleShape)
            .mvFocusRing(source, CircleShape)
            .mvClickable(source, enabled) {
                tick++
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(
            icon,
            contentDescription = null,
            tint = shownTint,
            size = iconSize,
            modifier =
                Modifier.mvIconFx(fx ?: com.musicverse.app.designsystem.mvAutoFx(icon), tick).mvSpin(spinning).graphicsLayer {
                    alpha = 1f - progress
                    scaleX = 1f - 0.5f * progress
                    scaleY = 1f - 0.5f * progress
                    rotationZ = -45f * progress
                },
        )
        MvIcon(
            MvIcons.Check,
            contentDescription = null,
            tint = shownTint,
            size = iconSize,
            modifier =
                Modifier.graphicsLayer {
                    alpha = progress
                    scaleX = 0.5f + 0.5f * progress
                    scaleY = 0.5f + 0.5f * progress
                    rotationZ = 45f * (1f - progress)
                },
        )
    }
}
