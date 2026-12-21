package com.musicverse.app.welcome

import androidx.compose.ui.graphics.graphicsLayer
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.GUEST_AVATAR_ID
import com.musicverse.app.ui.image.ProfileAvatar
import com.musicverse.app.ui.image.rememberDisplayProfile

/**
 * Layar 12 "Ready". Foto profil di tengah piringan, "Siap, [nama]", ringkasan yang benar-benar terjadi, satu tombol
 * (dipasang [OnboardingSteps]). Penanda onboarding selesai ditulis saat tombol itu ditekan, bukan di layar ini.
 *
 * Ringkasan: isi cadangan bila pemulihan di onboarding selesai di proses ini; selain itu kalimat umum per jenis
 * profil. "Playlist menyusul" hanya bila urutan peluncuran (impor data lama) belum selesai, yaitu saat Menyiapkan
 * berhenti karena batas waktu (HP lambat). Tidak ada angka yang dikarang.
 */
@Composable
internal fun ReadyPage(app: MusicVerseApp) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val profile = rememberDisplayProfile()
    val restore by app.onboardingRestore.state.collectAsState()
    val launchDone by app.startup.launch.collectAsState()

    // Nama akun yang belum selesai dimuat tidak ditampilkan sementara (sama seperti layar profil).
    val name = profile?.takeIf { !it.loading }?.name
    val isGuest = profile == null || profile.userId == GUEST_AVATAR_ID
    val summary = (restore as? RestoreState.Done)?.summary

    Spacer(Modifier.height(48.dp))
    Reveal(delayMs = 0) { CheckBadge(reduce = reduce, modifier = Modifier.size(56.dp)) }
    Reveal(delayMs = 60) { Title(stringResource(R.string.ob_ready_title_plain)) }
    Spacer(Modifier.height(28.dp))
    Reveal(delayMs = 140) {
        com.musicverse.app.ui.image.IdentityCard(
            name.orEmpty(), profile?.photoUrl, profile?.localAvatar, onEdit = null,
            modifier = Modifier.graphicsLayer { rotationZ = -6f },
        )
    }
    Spacer(Modifier.height(24.dp))
    if (summary != null) Body(stringResource(R.string.ob_restore_summary, summary.myPlaylists, summary.savedPlaylists))
    if (!launchDone || restore == RestoreState.Running) {
        Body(stringResource(R.string.ob_ready_pending))
    }
    if (restore == RestoreState.Failed) {
        Body(stringResource(R.string.ob_restore_failed_title))
        Spacer(Modifier.height(12.dp))
        MvButton(
            text = stringResource(R.string.ob_retry),
            onClick = { app.onboardingRestore.start() },
            variant = MvButtonVariant.Secondary,
        )
    }
    Spacer(Modifier.height(8.dp))
}

/** Lingkaran aksen dengan centang yang tergambar sekali (320 ms). Kurangi gerakan: langsung penuh. */
@Composable
private fun CheckBadge(
    reduce: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MvTheme.colors.accent
    val onAccent = MvTheme.colors.onAccent
    // Dibaca di komposisi: `MvTheme.motion` bukan lingkup suspend.
    val easing = MvTheme.motion.standard
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reduce) {
        if (!reduce) progress.animateTo(1f, tween(320, delayMillis = 420, easing = easing))
    }
    val measure = remember { PathMeasure() }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(accent)
        val tick =
            Path().apply {
                moveTo(w * 0.28f, h * 0.52f)
                lineTo(w * 0.44f, h * 0.67f)
                lineTo(w * 0.72f, h * 0.36f)
            }
        measure.setPath(tick, false)
        val drawn = Path()
        measure.getSegment(0f, measure.length * progress.value, drawn, true)
        drawPath(drawn, onAccent, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
