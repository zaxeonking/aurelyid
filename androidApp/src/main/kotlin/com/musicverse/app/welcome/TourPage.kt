package com.musicverse.app.welcome

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.ui.image.CoverImage

/** Tutorial 3 langkah: hanya gestur yang benar-benar ada di pemutar. */
@Composable
internal fun TourPage(onDone: () -> Unit) {
    val c = MvTheme.colors
    var step by rememberSaveable { mutableIntStateOf(0) }
    val loop = rememberInfiniteTransition(label = "hint")
    val t by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "t")
    val move = if (MvTheme.motion.reduce) 0.5f else t
    val hints = listOf(R.string.ob_tut_hold, R.string.ob_tut_swipe, R.string.ob_tut_close)

    Badge(HandIcon)
    Title(stringResource(R.string.ob_tut_title))
    Body(stringResource(R.string.ob_tut_step, step + 1, hints.size))
    Spacer(Modifier.height(16.dp))
    val shape = RoundedCornerShape(32.dp)
    Box(Modifier.fillMaxWidth().height(300.dp).pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                if (total < -60.dp.toPx()) step = minOf(step + 1, hints.lastIndex)
                if (total > 60.dp.toPx()) step = maxOf(step - 1, 0)
            },
        ) { _, d -> total += d }
    }.clip(shape).background(c.card).border(4.dp, c.line, shape)) {
        Canvas(Modifier.fillMaxSize()) {
            val p =
                when (step) {
                    0 -> Offset(size.width / 2, size.height * 0.3f)
                    1 -> Offset(size.width * (0.75f - 0.5f * move), size.height * 0.3f)
                    else -> Offset(size.width / 2, size.height * (0.15f + 0.25f * move))
                }
            drawCircle(c.ink.copy(alpha = 0.5f * (1f - move)), 12.dp.toPx() + 22.dp.toPx() * move, p, style = Stroke(2.dp.toPx()))
            drawCircle(c.ink.copy(alpha = 0.35f), 12.dp.toPx(), p)
        }
        BasicText(
            stringResource(hints[step]),
            modifier = Modifier.align(Alignment.BottomCenter).padding(28.dp),
            style = MvTheme.type.bodyLarge.copy(color = c.ink, textAlign = TextAlign.Center),
        )
    }
    Spacer(Modifier.height(16.dp))
    MvButton(
        text = stringResource(if (step == hints.lastIndex) R.string.ob_done else R.string.welcome_next),
        onClick = { if (step == hints.lastIndex) onDone() else step++ },
        modifier = Modifier.fillMaxWidth(),
        large = true,
    )
    Spacer(Modifier.height(8.dp))
    MvButton(text = stringResource(R.string.ob_skip), onClick = onDone, modifier = Modifier.fillMaxWidth(), variant = MvButtonVariant.Secondary)
}
