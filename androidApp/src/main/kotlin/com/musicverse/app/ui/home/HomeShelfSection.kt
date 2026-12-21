package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.MvLoadingDotsBlock
import com.musicverse.app.designsystem.MvTheme
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.home.ShelfAction
import com.musicverse.shared.home.ShelfData
import com.musicverse.shared.home.ShelfDef
import com.musicverse.shared.home.ShelfItem
import com.musicverse.shared.home.ShelfLayout
import com.musicverse.shared.home.ShelfPresentation
import com.musicverse.shared.home.ShelfState
import com.musicverse.shared.home.chartRows
import com.musicverse.shared.home.chartToggleLabel
import com.musicverse.shared.home.shelfPresentation
import com.musicverse.shared.home.toItems

/** Isi jendela deretan yang dipakai `HomeShelfSection` untuk kartu menyamping setelah kartu fitur (legacy `slice(3, 11)`). */
private const val FEATURE_ROW_FROM = 3
private const val FEATURE_ROW_TO = 11

/** Jumlah kartu pertama di deretan menyamping yang masuk bertingkat (35 ms per kartu). */
private const val SHELF_STAGGER_CARDS = 5

/**
 * Satu deretan kurasi Beranda (legacy `HomeShelf.tsx`). Status datang dari `HomeShelfStore` (dimuat saat deretan
 * masuk komposisi, D21-14); `Empty` = tidak menampilkan apa pun, termasuk jaraknya. Bentuk dipilih
 * `shelfPresentation`: Fitur (1 besar + 2 kecil + deretan), Majalah (kartu lebar + dua lajur bertingkat), Chart
 * (daftar ringkas bernomor + tombol tampilkan semua), atau Deretan menyamping.
 *
 * [onAction] menerima aksi item (buka playlist/album atau putar daftar lagu).
 */
@Composable
fun HomeShelfSection(
    def: ShelfDef,
    state: ShelfState,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onAction: (ShelfAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == ShelfState.Empty) return
    val data = (state as? ShelfState.Ready)?.data
    Column(modifier.fillMaxWidth().padding(top = HomeBlockSpacing)) {
        HomeSectionTitle(
            title = def.title,
            subtitle = def.subtitle,
            emoji = def.emoji,
            modifier = Modifier.padding(horizontal = gutter),
        )
        // Kerangka -> isi: pudar-silang (kerangka memudar cepat, isi memudar masuk), tinggi berubah mulus.
        val motion = MvTheme.motion
        val loaded = data != null
        AnimatedContent(
            targetState = loaded,
            transitionSpec = {
                if (motion.reduce) {
                    ContentTransform(EnterTransition.None, ExitTransition.None)
                } else {
                    fadeIn(tween(motion.ms(200), easing = motion.standard)) togetherWith
                        fadeOut(tween(motion.ms(120), easing = motion.standard))
                }
            },
            label = "shelf-load",
        ) { isLoaded ->
            if (isLoaded && data != null) {
                ShelfBody(def, data, gutter, currentKey, activity, onAction)
            } else {
                ShelfSkeleton(def.layout, gutter)
            }
        }
    }
}

@Composable
private fun ShelfSkeleton(
    layout: ShelfLayout,
    gutter: Dp,
) {
    // Tiga titik (bukan kerangka kartu): tinggi mendekati isi supaya shelf tak melompat saat data masuk.
    MvLoadingDotsBlock(Modifier.padding(horizontal = gutter), height = if (layout == ShelfLayout.Feature || layout == ShelfLayout.Magazine) 200.dp else 140.dp)
}

@Composable
private fun ShelfBody(
    def: ShelfDef,
    data: ShelfData,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onAction: (ShelfAction) -> Unit,
) {
    val shelfItems = data.toItems()
    when (shelfPresentation(def.layout, data)) {
        ShelfPresentation.Chart -> {
            val tracks = (data as ShelfData.Tracks).items
            var expanded by rememberSaveable(def.id) { mutableStateOf(false) }
            Column(Modifier.padding(horizontal = gutter)) {
                CompactTrackList(
                    tracks = chartRows(tracks, expanded),
                    limit = tracks.size,
                    currentKey = currentKey,
                    activity = activity,
                    onPlay = { onAction(ShelfAction.PlayTracks(tracks, it)) },
                    ranked = true,
                )
                chartToggleLabel(tracks.size, expanded)?.let { label ->
                    MvButton(
                        text = label,
                        onClick = { expanded = !expanded },
                        variant = MvButtonVariant.Secondary,
                        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 40.dp),
                    )
                }
            }
        }
        ShelfPresentation.Feature -> FeatureLayout(shelfItems, gutter, onAction)
        ShelfPresentation.Magazine -> MagazineLayout(shelfItems, gutter, onAction)
        ShelfPresentation.Row ->
            HomeHorizontalRow(gutter) {
                itemsIndexed(shelfItems, contentType = { _, _ -> "HomeShelfSection:itemsIndexed:154" }, key = { _, entry -> entry.key }) { index, item ->
                    // Hanya beberapa kartu pertama yang masuk bertingkat; sisanya langsung ada (gulir tidak diperlambat).
                    Box(if (index < SHELF_STAGGER_CARDS) Modifier.mvIn(index) else Modifier) {
                        ShelfMediaCard(item, onOpen = { onAction(item.action) })
                    }
                }
            }
    }
}

/** Satu kartu hero (3/5 lebar, 2 baris) + dua kartu kecil bertumpuk, tinggi 17rem; sisanya deretan menyamping. */
@Composable
private fun FeatureLayout(
    shelfItems: List<ShelfItem>,
    gutter: Dp,
    onAction: (ShelfAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = gutter).height(272.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FeatureCard(
                item = shelfItems[0],
                onOpen = { onAction(shelfItems[0].action) },
                hero = true,
                modifier = Modifier.weight(3f).fillMaxSize().mvIn(0),
            )
            Column(Modifier.weight(2f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (index in 1..2) {
                    FeatureCard(
                        item = shelfItems[index],
                        onOpen = { onAction(shelfItems[index].action) },
                        modifier = Modifier.weight(1f).fillMaxWidth().mvIn(index),
                    )
                }
            }
        }
        if (shelfItems.size > FEATURE_ROW_FROM) {
            HomeHorizontalRow(gutter) {
                itemsIndexed(shelfItems.subList(FEATURE_ROW_FROM, minOf(shelfItems.size, FEATURE_ROW_TO)), contentType = { _, _ -> "HomeShelfSection:itemsIndexed:194" }, key = { _, entry -> entry.key }) { index, item ->
                    Box(if (index < SHELF_STAGGER_CARDS) Modifier.mvIn(index + 2) else Modifier) {
                        ShelfMediaCard(item, onOpen = { onAction(item.action) })
                    }
                }
            }
        }
    }
}

/** Kartu lebar 16:10 lalu dua lajur: lajur kanan turun 32 dp supaya tepi atas tidak rata (legacy `pt-8`). */
@Composable
private fun MagazineLayout(
    shelfItems: List<ShelfItem>,
    gutter: Dp,
    onAction: (ShelfAction) -> Unit,
) {
    val rest = shelfItems.drop(1).take(4)
    Column(Modifier.padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.mvIn(0)) { EditorialCard(shelfItems[0], onOpen = { onAction(shelfItems[0].action) }, wide = true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                rest.filterIndexed { i, _ -> i % 2 == 0 }.forEachIndexed { n, item ->
                    Box(Modifier.mvIn(1 + n * 2)) { EditorialCard(item, onOpen = { onAction(item.action) }) }
                }
            }
            Column(Modifier.weight(1f).padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                rest.filterIndexed { i, _ -> i % 2 == 1 }.forEachIndexed { n, item ->
                    Box(Modifier.mvIn(2 + n * 2)) { EditorialCard(item, onOpen = { onAction(item.action) }) }
                }
            }
        }
    }
}
