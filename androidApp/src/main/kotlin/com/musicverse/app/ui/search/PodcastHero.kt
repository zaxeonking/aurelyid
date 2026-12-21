package com.musicverse.app.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFadeEdges
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.image.SoftBackdrop
import com.musicverse.shared.search.PodcastShow

/**
 * Hero acara podcast, gayanya sama dengan [ArtistHero]: sampul diburamkan jadi latar (kabut warna), sampul besar
 * bercincin aksen di tengah, judul besar, nama pembuat, dan pil jumlah episode. Sampul podcast persegi, jadi
 * dipotong dengan sudut membulat (bukan lingkaran) supaya tidak terpangkas.
 */
@Composable
internal fun PodcastHero(
    show: PodcastShow,
    episodeCount: Int,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val shape = RoundedCornerShape(28.dp)
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().clipToBounds().mvFadeEdges(top = 72.dp, bottom = 72.dp, start = 40.dp, end = 40.dp)) {
            // Latar "kabut": gambar dimuat sangat kecil (32 px) lalu direntangkan = sudah buram secara alami. Dulu memakai
            // Modifier.blur(36.dp) (RenderEffect) pada gambar penuh + pudar-silang 500 ms, yang dihitung ulang tiap frame
            // dan membuat halaman podcast berat saat dibuka/digulir.
            Box(Modifier.matchParentSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }.alpha(0.55f)) {
                SoftBackdrop(show.coverUrl, Modifier.matchParentSize())
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        listOf(c.accent.copy(alpha = 0.18f), c.bg.copy(alpha = 0.45f), c.bg.copy(alpha = 0.92f)),
                    ),
                ),
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(148.dp)
                    .border(BorderStroke(3.dp, Brush.sweepGradient(listOf(c.accent, c.coral, c.accentSoft, c.accent))), shape)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(22.dp)),
            ) { CoverImage(show.coverUrl, show.title) }
            BasicText(
                show.title,
                style = MvTheme.type.pageTitle.copy(color = c.ink, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (show.author.isNotEmpty()) {
                BasicText(
                    show.author,
                    style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (episodeCount > 0) {
                Row(
                    Modifier
                        .background(c.veil(0.10f), CircleShape)
                        .border(BorderStroke(1.dp, c.veil(0.12f)), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(6.dp).background(c.accent, CircleShape))
                    BasicText(
                        stringResource(R.string.podcasts_episode_count, episodeCount),
                        style = MvTheme.type.caption.copy(color = c.ink),
                    )
                }
            }
        }
    }
}

/** Tombol lebar \"Simpan ke Podcast\" dengan bentuk kapsul yang sama seperti tombol Acak di [ArtistActions]. */
@Composable
internal fun PodcastSaveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .mvPressScale(source)
            .clip(CircleShape)
            .background(c.raised, CircleShape)
            .border(BorderStroke(1.dp, c.veil(0.12f)), CircleShape)
            .mvClickable(source, true, onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(MvIcons.Music, contentDescription = null, tint = c.ink, size = 20.dp)
        Box(Modifier.width(8.dp))
        BasicText(stringResource(R.string.search_podcast_save), style = MvTheme.type.bodyMedium.copy(color = c.ink))
    }
}
