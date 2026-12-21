package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.mvSwap
import com.musicverse.app.designsystem.mvIconSwap
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.MvReveal
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.search.BackPill
import kotlin.math.roundToInt

/** Layar `/settings/update` (legacy `UpdateSettingsPage`): versi terpasang, cek versi baru, unduh dan pasang APK. */
@Composable
fun UpdateScreen(
    model: UpdateModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by model.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    val c = MvTheme.colors
    val shape = MvTheme.shapes.surface // legacy rounded-lg
    val phase = ui.phase
    val percent = ui.progress?.let { (it * 100).roundToInt() }
    val busy = phase == UpdatePhase.Checking || phase == UpdatePhase.Downloading
    val status =
        when (phase) {
            UpdatePhase.Idle -> stringResource(R.string.settings_update_idle)
            UpdatePhase.Checking -> stringResource(R.string.settings_update_checking)
            UpdatePhase.UpToDate -> stringResource(R.string.settings_update_uptodate)
            UpdatePhase.Available -> ui.release?.let { stringResource(R.string.settings_update_available, it.version) } ?: ""
            UpdatePhase.Error -> stringResource(R.string.settings_update_error)
            UpdatePhase.Downloading ->
                if (percent == null) {
                    stringResource(R.string.settings_update_downloading)
                } else {
                    stringResource(R.string.settings_update_downloading_percent, percent)
                }
            UpdatePhase.Ready -> stringResource(R.string.settings_update_ready)
            UpdatePhase.Failed -> stringResource(R.string.settings_update_failed)
            UpdatePhase.NeedPermission -> stringResource(R.string.settings_update_need_permission)
        }

    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_update), scroll = scroll)

        Column(
            modifier = Modifier.mvIn(1).fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            BasicText(stringResource(R.string.settings_update_installed), style = MvTheme.type.caption.copy(color = c.inkMuted))
            BasicText(
                ui.installed?.let { "v$it" } ?: "—",
                style = MvTheme.type.button.copy(color = c.ink), // legacy font-semibold
            )
        }

        Column(
            modifier = Modifier.mvIn(2).fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val swap = mvSwap()
            val iconSwap = mvIconSwap()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                // Ikon bertukar (cek <-> segarkan) dengan mengecil/membesar; saat memeriksa/mengunduh, ikon segarkan berputar.
                AnimatedContent(targetState = phase == UpdatePhase.UpToDate, transitionSpec = { iconSwap }, label = "update-icon") { ok ->
                    MvIcon(
                        if (ok) SettingsIcons.CheckCircle else SettingsIcons.RefreshCw,
                        contentDescription = null,
                        tint = c.accent,
                        size = MvTheme.dims.icon, // legacy h-5 w-5
                        modifier = Modifier.spinWhile(!ok && busy),
                    )
                }
                // Teks status berganti dengan memudar + naik tipis, bukan terganti mendadak.
                AnimatedContent(
                    targetState = status,
                    transitionSpec = { swap },
                    modifier = Modifier.weight(1f),
                    label = "update-status",
                ) { text ->
                    BasicText(
                        text,
                        style = MvTheme.type.body.copy(color = c.ink),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }

            val notes = ui.release?.notes.orEmpty()
            MvReveal(visible = phase == UpdatePhase.Available && notes.isNotBlank()) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(MvTheme.shapes.thumb)
                            .background(Color.Black.copy(alpha = 0.2f), MvTheme.shapes.thumb) // legacy rounded-md bg-black/20
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                ) {
                    SelectionContainer { BasicText(notes, style = MvTheme.type.caption.copy(color = c.inkMuted)) }
                }
            }

            MvReveal(visible = phase == UpdatePhase.Downloading) {
                UpdateProgressBar(ui.progress)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (phase == UpdatePhase.Available || phase == UpdatePhase.Failed) {
                    MvButton(
                        text = stringResource(if (phase == UpdatePhase.Failed) R.string.settings_update_retry else R.string.settings_update_download),
                        minHeight = 40.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { model.startDownload { url -> runCatching { uriHandler.openUri(url) } } },
                    )
                }
                if (phase == UpdatePhase.Ready || phase == UpdatePhase.NeedPermission) {
                    MvButton(
                        text = stringResource(R.string.settings_update_install),
                        minHeight = 40.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { model.install() },
                    )
                }
                if (phase != UpdatePhase.Downloading &&
                    phase != UpdatePhase.Available &&
                    phase != UpdatePhase.Ready &&
                    phase != UpdatePhase.NeedPermission
                ) {
                    MvButton(
                        text = stringResource(if (phase == UpdatePhase.Checking) R.string.settings_update_checking_short else R.string.settings_update_check),
                        variant = MvButtonVariant.Secondary,
                        enabled = !busy,
                        loading = phase == UpdatePhase.Checking,
                        minHeight = 40.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { model.check() },
                    )
                }
                if (phase == UpdatePhase.Available || phase == UpdatePhase.Ready) {
                    MvButton(
                        text = stringResource(R.string.settings_update_check_again),
                        variant = MvButtonVariant.Secondary,
                        minHeight = 40.dp,
                        onClick = { model.check() }, // legacy px-4, tanpa flex-1
                    )
                }
            }
        }
    }
}

/**
 * Bilah progres unduhan (legacy `bg-veil/10`, isi aksen). Ada persentase: isi mengalir halus ke nilai baru (bukan
 * melompat tiap pembaruan). Belum ada persentase: segmen 1/3 meluncur bolak-balik (indeterminate). Kurangi-gerakan:
 * isi langsung pindah, segmen indeterminate diam di awal.
 */
@Composable
private fun UpdateProgressBar(progress: Float?) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val shown by animateFloatAsState(
        targetValue = progress ?: 0f,
        animationSpec = tween(motion.ms(300), easing = motion.standard),
        label = "update-progress",
    )
    val sweep =
        if (progress == null && !motion.reduce) {
            val t = rememberInfiniteTransition(label = "update-indeterminate")
            t.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = motion.standard), RepeatMode.Reverse),
                label = "update-sweep",
            ).value
        } else {
            0f
        }
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(c.veil(0.10f)) // legacy bg-veil/10
                .semantics {
                    progressBarRangeInfo =
                        if (progress == null) ProgressBarRangeInfo.Indeterminate else ProgressBarRangeInfo(progress, 0f..1f)
                },
    ) {
        if (progress == null) {
            val seg = maxWidth / 3f
            Box(
                Modifier
                    .offset(x = (maxWidth - seg) * sweep)
                    .width(seg)
                    .fillMaxHeight()
                    .background(c.accent, CircleShape),
            )
        } else {
            Box(Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).fillMaxHeight().background(c.accent, CircleShape))
        }
    }
}

/** Berputar terus (900 ms/putaran) hanya selama [active]; transisi tak-hingga baru dibuat saat aktif supaya tidak menahan frame saat diam. */
@Composable
private fun Modifier.spinWhile(active: Boolean): Modifier {
    if (!active || MvTheme.motion.reduce) return this
    val transition = rememberInfiniteTransition(label = "update-spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing)),
        label = "update-spin-angle",
    )
    return this.graphicsLayer { rotationZ = angle }
}
