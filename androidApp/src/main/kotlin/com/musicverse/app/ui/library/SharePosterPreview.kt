package com.musicverse.app.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.player.buildCardBitmap
import com.musicverse.shared.playerui.cardFileName
import com.musicverse.app.ui.saveBitmapToGallery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pratinjau sheet bagikan = POSTER-nya langsung. Lagu: kartu 9:16. Playlist: poster kipas sampul 1200x630 ([buildPlaylistPoster]), SAMA dengan gambar pratinjau tautan di web.
 * Tanpa tombol terpisah: ketuk poster = simpan gambarnya ke Galeri (Pictures/Aurely). Membagikan tautan lewat tombol di sheet.
 * Android 6-9 meminta izin penyimpanan dulu (Android 10+ tanpa izin).
 * Poster gagal dibuat = [fallback] (kipas sampul lama) supaya sheet tidak kosong.
 */
@Composable
internal fun SharePosterPreview(
    ui: ShareLinkUi,
    fallback: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val label = stringResource(if (ui.song) R.string.share_card_label else R.string.share_card_label_playlist)
    val brand = stringResource(R.string.share_card_brand)
    val savedMsg = stringResource(R.string.share_poster_saved)
    val failedMsg = stringResource(R.string.share_poster_save_failed)
    val permissionMsg = stringResource(R.string.share_poster_need_permission)
    val subtitle = if (ui.song) ui.subtitle.orEmpty() else stringResource(R.string.share_card_songs, ui.trackCount)
    val cover = ui.covers.firstOrNull()
    val seed = "${ui.title}$subtitle"
    // Pasangan (bitmap, selesai). selesai && bitmap == null = gagal.
    val covers = ui.covers
    val state by produceState<Pair<Bitmap?, Boolean>>(null to false, ui.title, subtitle, covers, label, ui.song) {
        value = null to false
        val bmp =
            runCatching {
                // Playlist: poster kipas sampul 1200x630 (sama dengan gambar pratinjau tautan). Lagu: kartu 9:16 lama.
                if (ui.song) buildCardBitmap(ui.title, subtitle, seed, cover, label, brand)
                else buildPlaylistPoster(ui.title, subtitle, seed, covers)
            }.getOrNull()
        value = bmp to true
    }
    val (bitmap, done) = state
    var saving by remember { mutableStateOf(false) }

    // Simpan poster yang SAMA dengan yang tampil (tidak dirender ulang). Satu ketukan = satu berkas; ketukan ganda diabaikan.
    fun save(bmp: Bitmap) {
        if (saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { saveBitmapToGallery(context, bmp, cardFileName(System.currentTimeMillis())) }
            saving = false
            Toast.makeText(context, if (ok) savedMsg else failedMsg, Toast.LENGTH_SHORT).show()
        }
    }

    // Android 6-9: menulis ke Pictures butuh izin penyimpanan.
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val bmp = bitmap
            if (granted && bmp != null) save(bmp) else if (!granted) Toast.makeText(context, permissionMsg, Toast.LENGTH_SHORT).show()
        }

    if (done && bitmap == null) {
        fallback()
        return
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            (if (ui.song) Modifier.height(380.dp).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().padding(horizontal = 12.dp).aspectRatio(POSTER_W.toFloat() / POSTER_H))
                .clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, enabled = bitmap != null && !saving) {
                    val bmp = bitmap ?: return@clickable
                    val needsPermission =
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save(bmp)
                },
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = ui.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                MvSpinner(color = MvTheme.colors.accent, size = 28.dp)
            }
        }
        BasicText(
            stringResource(R.string.share_poster_hint),
            style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted, textAlign = TextAlign.Center),
        )
    }
}
