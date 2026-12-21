package com.musicverse.app.ui.search

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvPerf
import com.musicverse.app.designsystem.mvSoftBlur
import com.musicverse.shared.domain.track.Track

/**
 * Kepala halaman album/playlist katalog, gayanya sama dengan header playlist ([MyPlaylistHero]): sampul selebar layar
 * yang memudar ke latar (blur progresif di Android 12+), judul + artis + "N lagu, durasi" di kiri bawah. Isinya tetap
 * (milik katalog), jadi tidak ada tombol ubah/hapus/urutkan seperti playlist sendiri.
 */
@Composable
internal fun AlbumSleeve(
    title: String,
    byline: String?,
    coverUrl: String?,
    tracks: List<Track>,
) {
    val c = MvTheme.colors
    val minutes = tracks.sumOf { it.durationSeconds ?: 0 } / 60
    val count = if (tracks.isEmpty()) null else stringResource(R.string.search_song_count, tracks.size)
    val length = if (minutes > 0) stringResource(R.string.search_detail_minutes, minutes) else null
    val urls = remember(coverUrl) { listOfNotNull(coverUrl?.takeIf { it.isNotBlank() }) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
        CoverMosaic(urls, title, Modifier.fillMaxSize())
        // Pudar atas: tepi atas sampul lebur ke warna latar, tanpa garis batas keras.
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopStart)
                .background(
                    Brush.verticalGradient(
                        0f to c.bg,
                        0.15f to c.bg.copy(alpha = 0.92f),
                        0.35f to c.bg.copy(alpha = 0.72f),
                        0.55f to c.bg.copy(alpha = 0.42f),
                        0.78f to c.bg.copy(alpha = 0.16f),
                        1f to c.bg.copy(alpha = 0f),
                    ),
                ),
        )
        // Blur progresif bawah (Android 12+): salinan sampul yang diburamkan, hanya terlihat di separuh bawah.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MvPerf.blurOn) {
            CoverMosaic(
                urls,
                title,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to Color.Transparent,
                                0.62f to Color.Black,
                                1f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .mvSoftBlur(),
            )
        }
        // Gelapkan bawah supaya teks terbaca dan tidak ada tepi sampul di batas bawah.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.3f to c.bg.copy(alpha = 0f),
                        0.5f to c.bg.copy(alpha = 0.3f),
                        0.68f to c.bg.copy(alpha = 0.68f),
                        0.82f to c.bg.copy(alpha = 0.92f),
                        0.93f to c.bg,
                        1f to c.bg,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
        ) {
            BasicText(
                title,
                style = MvTheme.type.pageTitle.copy(color = c.ink),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (byline != null) {
                BasicText(
                    byline,
                    style = MvTheme.type.body.copy(color = c.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            val facts = listOfNotNull(count, length).joinToString(" \u2022 ")
            if (facts.isNotEmpty()) {
                BasicText(facts, style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
