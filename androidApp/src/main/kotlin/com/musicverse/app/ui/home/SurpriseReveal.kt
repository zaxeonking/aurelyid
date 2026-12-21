package com.musicverse.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.home.SurpriseMix
import com.musicverse.shared.home.SurpriseTarget
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvOverlayHandle
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val CARD_COUNT = 6
private const val SHUFFLE_MS = 1_300
private const val FLIP_MS = 500
private const val HOLD_MS = 900L
private val CardSize = 128.dp

/**
 * Isi sheet "Kejutan": kartu dikocok, satu kartu terbalik memperlihatkan [target] (yang sudah dipilih sebelumnya,
 * animasi ini hanya menyajikannya). [onReveal] dipanggil sekali: setelah hasil sempat terbaca, atau saat "Lewati".
 * Menutup sheet sebelum itu = batal.
 */
@Composable
internal fun SurpriseReveal(
    targetState: State<SurpriseTarget?>,
    onReveal: () -> Unit,
) {
    val c = MvTheme.colors
    val haptic = LocalHapticFeedback.current
    val shuffle = remember { Animatable(0f) }
    val flip = remember { Animatable(0f) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        shuffle.animateTo(1f, tween(SHUFFLE_MS, easing = LinearEasing))
        // Hasil undian masih dimuat dari jaringan: terus kocok sampai ada (t=0 dan t=1 sama-sama tumpukan diam).
        while (targetState.value == null) {
            shuffle.snapTo(0f)
            shuffle.animateTo(1f, tween(SHUFFLE_MS, easing = LinearEasing))
        }
        flip.animateTo(1f, tween(FLIP_MS, easing = FastOutSlowInEasing))
        revealed = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(HOLD_MS)
        onReveal()
    }

    val target = targetState.value
    val title: String
    val subtitle: String
    val coverUrl: String?
    val seed: String
    when (target) {
        null -> {
            title = ""
            subtitle = ""
            coverUrl = null
            seed = ""
        }
        is SurpriseTarget.Song -> {
            title = target.track.title
            subtitle = target.track.artistText
            coverUrl = target.track.coverUrl
            seed = "${target.track.title}${target.track.album}"
        }
        is SurpriseTarget.Link -> {
            title = target.link.title
            subtitle = target.link.subtitle.orEmpty()
            coverUrl = target.link.coverUrl
            seed = "${target.link.kind.key}${target.link.id}"
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(CardSize + 80.dp), contentAlignment = Alignment.Center) {
            // Kartu terakhir = pemenang, digambar paling atas.
            repeat(CARD_COUNT) { index ->
                val winner = index == CARD_COUNT - 1
                val shape = MvTheme.shapes.leaf(24.dp, 10.dp)
                Box(
                    Modifier
                        .size(CardSize)
                        .graphicsLayer {
                            val t = shuffle.value
                            // Ayunan yang membesar lalu kembali ke tumpukan.
                            val wave = sin(t * PI.toFloat() * 5f + index * 1.7f) * sin(t * PI.toFloat())
                            val spread = index - (CARD_COUNT - 1) / 2f
                            val f = flip.value
                            val rest = if (winner) 1f - f else 1f
                            translationX = (wave * 90.dp.toPx() + spread * 5.dp.toPx()) * rest
                            rotationZ = (wave * 14f + spread * 3f) * rest
                            if (winner) {
                                val scale = 1f + 0.22f * f
                                scaleX = scale
                                scaleY = scale
                                translationY = -sin(f * PI.toFloat()) * 16.dp.toPx()
                                // Lewat 90 derajat sisi depan diputar dari -90 supaya sampul tidak tercermin.
                                rotationY = if (f < 0.5f) f * 180f else (f - 1f) * 180f
                                cameraDistance = 12f * density
                            } else {
                                alpha = 1f - 0.65f * f
                                translationY = abs(wave) * 10.dp.toPx()
                            }
                        }.clip(shape)
                        .background(c.raised)
                        .border(1.dp, c.accent.copy(alpha = 0.5f), shape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (winner && flip.value >= 0.5f) {
                        CoverImage(coverUrl, seed, title = title, artist = subtitle)
                    } else {
                        Box(Modifier.fillMaxSize().background(c.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            MvIcon(MvIcons.Dice, contentDescription = null, tint = c.accent, size = 40.dp)
                        }
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().height(64.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                if (revealed) title else stringResource(R.string.home_surprise_shuffling),
                style = MvTheme.type.bodyMedium.copy(color = c.ink, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (revealed && subtitle.isNotBlank()) {
                BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MvButton(stringResource(R.string.home_surprise_skip), onClick = onReveal, variant = MvButtonVariant.Secondary)
    }
}

/**
 * Peluncur "Kejutan" yang dipakai Beranda DAN Cari, jadi animasinya sama persis: sheet kartu-dikocok terbuka seketika
 * selagi [load] mengundi tema dari jaringan; setelah hasil ada, satu kartu terbalik memperlihatkan lagu pertama, lalu
 * [onPlay] memutar seluruh mix. [load] null = gagal: sheet ditutup dan [onFailed] dipanggil. Kurangi-gerakan: tanpa sheet.
 */
@Composable
internal fun rememberSurpriseLauncher(
    load: suspend () -> SurpriseMix?,
    onPlay: (SurpriseMix) -> Unit,
    onFailed: () -> Unit,
    onBusyChange: (Boolean) -> Unit = {},
): () -> Unit {
    val overlays = LocalMvOverlays.current
    val reduce = MvTheme.motion.reduce
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.home_speed_dial_surprise)
    val currentLoad by rememberUpdatedState(load)
    val currentPlay by rememberUpdatedState(onPlay)
    val currentFailed by rememberUpdatedState(onFailed)
    val currentBusy by rememberUpdatedState(onBusyChange)
    var busy by remember { mutableStateOf(false) }
    return launch@{
        if (busy) return@launch
        busy = true
        currentBusy(true)
        scope.launch {
            val target = mutableStateOf<SurpriseTarget?>(null)
            var mix: SurpriseMix? = null
            var chosen = false
            var dismissed = false
            val finish = {
                busy = false
                currentBusy(false)
            }
            var handle: MvOverlayHandle? = null
            if (!reduce) {
                handle =
                    overlays.showSheet(
                        title = title,
                        scrollable = true,
                        onDismissed = {
                            dismissed = true
                            val m = mix
                            if (m != null) {
                                finish()
                                if (chosen) currentPlay(m)
                            }
                        },
                    ) { dismiss ->
                        SurpriseReveal(target, onReveal = {
                            chosen = true
                            dismiss()
                        })
                    }
            }
            val result =
                try {
                    currentLoad()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    handle?.dismiss()
                    finish()
                    throw e
                } catch (e: Exception) {
                    null
                }
            if (result == null || result.tracks.isEmpty()) {
                handle?.dismiss()
                finish()
                currentFailed()
                return@launch
            }
            mix = result
            if (reduce) {
                finish()
                currentPlay(result)
            } else if (dismissed) {
                // Sheet sudah ditutup sebelum hasil siap ("Lewati" dulu): putar bila memang memilih lewati.
                finish()
                if (chosen) currentPlay(result)
            } else {
                target.value = SurpriseTarget.Song(result.tracks.first())
            }
        }
    }
}
