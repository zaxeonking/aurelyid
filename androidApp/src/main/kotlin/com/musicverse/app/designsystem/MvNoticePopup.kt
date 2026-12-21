package com.musicverse.app.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.musicverse.app.R

/**
 * Popup pemberitahuan satu tombol (OK) untuk hasil tindakan di Pengaturan: masuk, keluar, simpan, cadangan, dll.
 * Pengganti teks/toast sebaris. [ok] true = judul "Berhasil" (aksen), false = judul "Terjadi masalah" (merah).
 */
@Composable
fun MvNoticeDialog(
    message: String,
    ok: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.runtime.CompositionLocalProvider(LocalMvBackdrop provides null) {
            Column(
                modifier =
                    modifier
                        .mvPopIn()
                        .fillMaxWidth()
                        .clip(MvTheme.shapes.surface)
                        .mvPopupSurface(MvTheme.shapes.surface)
                        .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(
                    text = stringResource(if (ok) R.string.notice_title_success else R.string.notice_title_error),
                    style = MvTheme.type.emptyTitle.copy(color = if (ok) c.accent else c.danger),
                    modifier = Modifier.semantics { heading() },
                )
                BasicText(message, style = MvTheme.type.body.copy(color = c.ink))
                MvPopupButton(
                    text = stringResource(R.string.notice_ok),
                    variant = MvButtonVariant.Primary,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * Menampilkan [MvNoticeDialog] setiap kali [value] berisi pesan baru. Pesan disalin ke state lokal, jadi popup tidak
 * hilang sendiri bila model mengosongkannya (mis. pengatur waktu). [onDismiss] dipanggil saat ditutup (OK, ketuk luar,
 * atau Kembali) supaya model membuang pesan dan popup tidak muncul lagi saat layar dibuka ulang.
 */
@Composable
fun <T : Any> MvNoticePopup(
    value: T?,
    ok: (T) -> Boolean,
    text: @Composable (T) -> String,
    onDismiss: () -> Unit,
) {
    var shown by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(value) { if (value != null) shown = value }
    val current = shown ?: return
    MvNoticeDialog(
        message = text(current),
        ok = ok(current),
        onDismiss = {
            shown = null
            onDismiss()
        },
    )
}
