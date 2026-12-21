package com.musicverse.app.thermal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import kotlinx.coroutines.delay

/** Peringatan hilang sendiri setelah ini; ketuk untuk menutup lebih cepat. */
private const val AUTO_HIDE_MS = 10_000L

/**
 * Pil peringatan di atas layar saat HP panas: "mungkin sedikit lag". Muncul sekali per kejadian panas: sesudah
 * ditutup (ketuk / otomatis) tidak muncul lagi sampai HP dingin dulu lalu panas lagi. Tidak menangkap sentuhan
 * di luar pil.
 */
@Composable
fun ThermalWarningBanner(
    hot: Boolean,
    modifier: Modifier = Modifier,
) {
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(hot) { if (!hot) dismissed = false }
    LaunchedEffect(hot, dismissed) {
        if (hot && !dismissed) {
            delay(AUTO_HIDE_MS)
            dismissed = true
        }
    }
    val c = MvTheme.colors
    val shape = RoundedCornerShape(24.dp)
    AnimatedVisibility(
        visible = hot && !dismissed,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
    ) {
        Column(
            modifier =
                Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .mvSurface(MvSurfaceRole.Card, shape, floating = true)
                    .pointerInput(Unit) { detectTapGestures { dismissed = true } }
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            BasicText(
                stringResource(R.string.thermal_warning_title),
                style = MvTheme.type.cardTitle.copy(color = c.danger),
            )
            BasicText(
                stringResource(R.string.thermal_warning_body),
                style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
