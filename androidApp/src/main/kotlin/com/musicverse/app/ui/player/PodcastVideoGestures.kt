package com.musicverse.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.designsystem.MvTheme

private const val SKIP_SECONDS = 10

/**
 * Gestur video podcast, dipakai layar tegak dan miring: ketuk = [onTap], ketuk dua kali kiri/kanan = mundur/maju 10 dtk,
 * tahan lama = 2x selama jari menempel. [enabled] false (bukan podcast) = hanya ketuk biasa.
 * Mengembalikan modifier dan status "sedang 2x" untuk penanda di layar.
 */
@Composable
internal fun rememberVideoGestures(
    enabled: Boolean,
    onTap: () -> Unit,
): Pair<Modifier, Boolean> {
    val host = (LocalContext.current.applicationContext as MusicVerseApp).playbackHost
    val tap by rememberUpdatedState(onTap)
    var fast by remember { mutableStateOf(false) }
    DisposableEffect(host) { onDispose { if (fast) host.holdFast(false) } }
    val modifier =
        Modifier.pointerInput(enabled) {
            if (!enabled) {
                detectTapGestures { tap() }
                return@pointerInput
            }
            detectTapGestures(
                onTap = { tap() },
                onDoubleTap = { host.skipBy(if (it.x < size.width / 2) -SKIP_SECONDS else SKIP_SECONDS) },
                onLongPress = {
                    fast = true
                    host.holdFast(true)
                },
                onPress = {
                    tryAwaitRelease()
                    // Dilepas atau dibatalkan (mis. jadi seretan): kembali ke kecepatan pilihan pengguna.
                    if (fast) {
                        fast = false
                        host.holdFast(false)
                    }
                },
            )
        }
    return modifier to fast
}

/** Tombol -10 / +10 di tengah video, tampil bersama kontrol lain. */
@Composable
internal fun SkipButtons(
    modifier: Modifier = Modifier,
    onUsed: () -> Unit = {},
) {
    val host = (LocalContext.current.applicationContext as MusicVerseApp).playbackHost
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(96.dp)) {
        for (seconds in listOf(-SKIP_SECONDS, SKIP_SECONDS)) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(role = Role.Button) {
                        onUsed()
                        host.skipBy(seconds)
                    },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    if (seconds > 0) "+$seconds" else "$seconds",
                    style = MvTheme.type.body.copy(color = Color.White, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
internal fun FastBadge(modifier: Modifier = Modifier) {
    BasicText(
        "2x ▶▶",
        style = MvTheme.type.body.copy(color = Color.White, fontWeight = FontWeight.Bold),
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}
