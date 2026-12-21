package com.musicverse.app.ui.update

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.sync.LoginSyncFlow
import com.musicverse.app.sync.LoginSyncPhase
import com.musicverse.app.sync.LoginSyncUi
import com.musicverse.app.ui.settings.SettingsIcons
import com.musicverse.shared.designsystem.SurfaceStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Kartu sync masih terbuka selama ini; lewat itu otomatis disembunyikan jadi bar tipis di atas layar ("kalau lama"). */
private const val AUTO_MINIMIZE_MS = 15_000L

private val TOP_GAP = 8.dp

/**
 * Popup "sync ke database" sesudah login, gaya sama dengan kartu pembaruan ([UpdateBanner]): pil kaca keluar dari tengah
 * atas, tepi bercahaya, tombol pil di bawah. Tahap:
 * - berjalan: judul + tahap + batang progres + persen, tombol "Sembunyikan" (juga tarik ke atas; otomatis setelah
 *   [AUTO_MINIMIZE_MS]). Tersembunyi = hanya bar tipis ([LoginSyncTopBar]);
 * - cadangan lebih banyak: konfirmasi "Pulihkan?" (Nanti / Pulihkan), sama bentuknya dengan konfirmasi pembaruan;
 * - gagal: Nanti / Coba lagi; selesai: centang singkat lalu hilang.
 * [suppressed] = true bila kartu pembaruan sedang tampil di tempat yang sama (jangan bertumpuk).
 */
@Composable
fun LoginSyncBanner(
    ui: LoginSyncUi,
    flow: LoginSyncFlow,
    suppressed: Boolean,
    modifier: Modifier = Modifier,
) {
    val show =
        !suppressed &&
            when (ui.phase) {
                LoginSyncPhase.Idle -> false
                LoginSyncPhase.AskRestore, LoginSyncPhase.Failed -> true
                else -> !ui.minimized
            }
    val motion = MvTheme.motion

    LaunchedEffect(ui.running) {
        if (ui.running && !ui.minimized) {
            delay(AUTO_MINIMIZE_MS)
            flow.minimize()
        }
    }

    // Isi terakhir tetap tergambar selama animasi keluar.
    val holder = remember { arrayOfNulls<LoginSyncUi>(1) }
    if (show) holder[0] = ui
    val shown = holder[0] ?: ui

    val grow = remember { Animatable(0f) }
    val content = remember { Animatable(0f) }
    val actions = remember { Animatable(0f) }
    var alive by remember { mutableStateOf(false) }

    LaunchedEffect(show) {
        if (show) {
            alive = true
            if (motion.reduce) {
                grow.snapTo(1f)
                content.snapTo(1f)
                actions.snapTo(1f)
            } else {
                coroutineScope {
                    launch { grow.animateTo(1f, spring(dampingRatio = 1f, stiffness = 170f)) }
                    launch {
                        delay(240)
                        content.animateTo(1f, tween(420, easing = motion.standard))
                    }
                    launch {
                        delay(520)
                        actions.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 260f))
                    }
                }
            }
        } else if (alive) {
            if (!motion.reduce) {
                coroutineScope {
                    launch { actions.animateTo(0f, tween(160, easing = motion.standard)) }
                    launch { content.animateTo(0f, tween(150, easing = motion.standard)) }
                    launch {
                        delay(40)
                        grow.animateTo(0f, tween(320, easing = motion.standard))
                    }
                }
            }
            alive = false
        }
    }
    if (!alive) return

    LoginSyncCard(shown, flow, grow, content, actions, modifier)
}

@Composable
private fun LoginSyncCard(
    ui: LoginSyncUi,
    flow: LoginSyncFlow,
    grow: Animatable<Float, *>,
    content: Animatable<Float, *>,
    actions: Animatable<Float, *>,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val phase = ui.phase
    val running = ui.running
    val asking = phase == LoginSyncPhase.AskRestore
    val failed = phase == LoginSyncPhase.Failed
    val done = phase == LoginSyncPhase.Done
    val tone = if (failed) c.danger else if (c.isDark) c.accent else c.accentDeep

    val title =
        stringResource(
            when {
                failed -> R.string.login_sync_failed_title
                asking -> R.string.login_sync_ask_title
                done -> R.string.login_sync_title_done
                else -> R.string.login_sync_title
            },
        )
    val body: String? =
        when {
            failed -> stringResource(R.string.login_sync_failed_body, ui.failDetail)
            asking ->
                ui.ask?.let {
                    stringResource(R.string.login_sync_ask_body, it.parts) +
                        if (it.mixed) " " + stringResource(R.string.login_sync_ask_body_mixed) else ""
                }
            done -> stringResource(ui.doneRes)
            else -> null
        }
    val regionLabel = stringResource(R.string.login_sync_region)

    val swipeAway: () -> Unit = {
        when {
            running -> flow.minimize()
            asking -> flow.answerRestore(false)
            else -> flow.dismiss()
        }
    }

    val infinite = rememberInfiniteTransition(label = "login-sync-glow")
    val angle = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Restart),
        label = "login-sync-glow-angle",
    )
    val breathe = infinite.animateFloat(
        initialValue = 0.8f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse),
        label = "login-sync-glow-breathe",
    )
    val glowColors = remember(c.accent, c.accentSoft, c.coral, c.accentDeep) { listOf(c.accent, c.accentSoft, c.coral, c.accentDeep, c.accent) }
    val solidSurface = c.surface == SurfaceStyle.Outline
    val shape = RoundedCornerShape(28.dp)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dismissDistance = with(density) { 40.dp.toPx() }
    val rise = with(density) { 14.dp.toPx() }
    val maxDown = with(density) { 12.dp.toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    Column(
        modifier =
            modifier
                .padding(start = 12.dp, end = 12.dp, top = TOP_GAP)
                .widthIn(max = 448.dp)
                .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .growSize { grow.value }
                .graphicsLayer {
                    val g = grow.value
                    alpha = (g * 4f).coerceIn(0f, 1f)
                    translationY = -(1f - g) * rise + dragY
                }
                .glowBorder(glowColors, { angle.value }, { breathe.value }, c.isDark)
                .clip(shape)
                .mvSurface(MvSurfaceRole.Card, shape, floating = true, solid = solidSurface)
                .semantics { contentDescription = regionLabel }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragY < -dismissDistance) {
                                swipeAway()
                            } else {
                                scope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { v, _ -> dragY = v } }
                            }
                        },
                        onDragCancel = {
                            scope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { v, _ -> dragY = v } }
                        },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            dragY = if (dy > 0f && dragY >= 0f) (dragY + dy * 0.2f).coerceAtMost(maxDown) else (dragY + dy).coerceAtMost(maxDown)
                        },
                    )
                },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val t = content.value.coerceIn(0f, 1f)
                        alpha = t
                        translationY = (1f - t) * rise * 0.5f
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppBadge()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        BasicText(
                            "Aurely",
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            title,
                            style = MvTheme.type.cardTitle.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (body != null) {
                            BasicText(
                                body,
                                style = MvTheme.type.bodyMedium.copy(color = if (failed) c.danger else c.inkMuted),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (running) SyncProgressBlock(fraction = ui.fraction, label = ui.stepRes, tone = tone)
            }
        }

        if (!done) {
            Row(
                Modifier
                    .growHeight { actions.value }
                    .graphicsLayer {
                        val a = actions.value
                        alpha = a.coerceIn(0f, 1f)
                        translationY = -(1f - a) * rise
                        val s = 0.88f + 0.12f * a.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    running ->
                        PillAction(
                            text = stringResource(R.string.login_sync_hide),
                            icon = MvIcons.Close,
                            tint = c.inkMuted,
                            onClick = flow::minimize,
                        )
                    asking -> {
                        PillAction(
                            text = stringResource(R.string.login_sync_ask_later),
                            icon = MvIcons.Close,
                            tint = c.inkMuted,
                            onClick = { flow.answerRestore(false) },
                        )
                        PillAction(
                            text = stringResource(R.string.login_sync_ask_restore),
                            icon = MvIcons.Check,
                            tint = c.onAccent,
                            fill = c.accent,
                            onClick = { flow.answerRestore(true) },
                        )
                    }
                    failed -> {
                        PillAction(
                            text = stringResource(R.string.login_sync_ask_later),
                            icon = MvIcons.Close,
                            tint = c.inkMuted,
                            onClick = flow::dismiss,
                        )
                        PillAction(
                            text = stringResource(R.string.login_sync_retry),
                            icon = SettingsIcons.RefreshCw,
                            tint = c.onDanger,
                            fill = c.danger,
                            onClick = flow::retry,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncProgressBlock(
    fraction: Float,
    @StringRes label: Int,
    tone: Color,
) {
    val c = MvTheme.colors
    val shown = mvAnimatedFloat(fraction.coerceIn(0f, 1f), "login-sync-progress", durationMs = 400).value
    val desc = stringResource(R.string.login_sync_bar_desc)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(c.veil(0.16f), CircleShape)
                .semantics { contentDescription = desc },
        ) {
            Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(CircleShape).background(tone, CircleShape))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(
                stringResource(label),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            BasicText("${(fraction.coerceIn(0f, 1f) * 100).roundToInt()}%", style = MvTheme.type.button.copy(color = tone))
        }
    }
}

/**
 * Bar progres tipis saat kartu disembunyikan: menempel di PALING ATAS layar, 2 dp dari tepi atas, tinggi 3 dp, tidak
 * menangkap sentuhan. Taruh di akar layar (di atas bar status), bukan di dalam area halaman.
 */
@Composable
fun LoginSyncTopBar(
    ui: LoginSyncUi,
    modifier: Modifier = Modifier,
) {
    if (!ui.minimized || !(ui.running || ui.phase == LoginSyncPhase.Done)) return
    val c = MvTheme.colors
    val shown = mvAnimatedFloat(ui.fraction.coerceIn(0f, 1f), "login-sync-top", durationMs = 400).value
    val desc = stringResource(R.string.login_sync_bar_desc)
    Box(
        modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
            .height(3.dp)
            .background(c.veil(0.10f))
            .semantics { contentDescription = desc },
    ) {
        Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(c.accent))
    }
}
