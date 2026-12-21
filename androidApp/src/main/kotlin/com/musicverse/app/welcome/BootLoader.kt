package com.musicverse.app.welcome

import android.graphics.drawable.AnimatedVectorDrawable
import android.view.View
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme

/** Langkah persiapan yang sedang berjalan, untuk teks status di bawah spinner. */
internal enum class BootStep { Fonts, Config, Data, Warm, Done }

/**
 * Layar spinner sesudah splash pada pemasangan baru / habis pembaruan: di sinilah database dibuat, data lama diimpor,
 * konfigurasi dimuat, dan isi aplikasi dikomposisi pertama kali (bukan di balik splash lagi).
 *
 * Spinner "Orbit EQ" ([R.drawable.mv_boot_spinner]) sengaja berupa `AnimatedVectorDrawable` di `ImageView`, bukan animasi
 * Compose: animasinya dijalankan RenderThread, jadi tetap mulus walau thread utama tersendat menyusun aplikasi (kode
 * belum dikompilasi AOT di pemasangan pertama). Teks di bawahnya hampir statis supaya tidak ikut tersendat.
 * Menelan sentuhan dan tombol Kembali; animasi keluar (memudar) dipegang [WelcomeGate].
 */
@Composable
internal fun BootLoaderScreen(step: BootStep) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val accent = c.accent.toArgb()
    BackHandler(enabled = true) { }
    // Masuk sekali: spinner membesar sedikit + teks memudar (singkat, di awal saat thread utama masih lega).
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
    val description = stringResource(R.string.prep_title)

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }.statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setImageDrawable(ctx.getDrawable(R.drawable.mv_boot_spinner)?.mutate())
                    }
                },
                update = { view ->
                    val avd = view.drawable as? AnimatedVectorDrawable
                    avd?.setTint(accent)
                    // "Kurangi gerakan": bingkai diam (busur + batang logo), tanpa putaran.
                    if (reduce) {
                        avd?.stop()
                    } else if (avd != null && !avd.isRunning) {
                        avd.start()
                    }
                },
                onRelease = { view -> (view.drawable as? AnimatedVectorDrawable)?.stop() },
                modifier =
                    Modifier
                        .size(136.dp)
                        .semantics { contentDescription = description }
                        .graphicsLayer {
                            val p = enter.value
                            alpha = p
                            val s = 0.82f + 0.18f * p
                            scaleX = s
                            scaleY = s
                        },
            )
            Spacer(Modifier.height(36.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier.graphicsLayer {
                        val p = enter.value
                        alpha = p
                        translationY = 12.dp.toPx() * (1f - p)
                    },
            ) {
                BasicText(
                    stringResource(R.string.app_name),
                    style =
                        MvTheme.type.pageTitle.copy(
                            color = c.ink,
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            letterSpacing = (-0.02).em,
                            textAlign = TextAlign.Center,
                        ),
                )
                Spacer(Modifier.height(10.dp))
                Crossfade(
                    targetState = step,
                    animationSpec = tween(if (reduce) 0 else 220),
                    label = "bootStep",
                ) { s ->
                    BasicText(
                        stringResource(
                            when (s) {
                                BootStep.Fonts -> R.string.prep_s1_t
                                BootStep.Config -> R.string.prep_cfg_t
                                BootStep.Data -> R.string.prep_s2_t
                                BootStep.Warm -> R.string.prep_s3_t
                                BootStep.Done -> R.string.prep_status_done
                            },
                        ),
                        style =
                            MvTheme.type.label.copy(
                                color = c.accent,
                                letterSpacing = 0.06.em,
                                textAlign = TextAlign.Center,
                            ),
                    )
                }
            }
        }
    }
}
