package id.my.aurely.app.ui

import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import id.my.aurely.app.designsystem.MvTheme

/** Halaman penuh yang masuk dan keluar dengan geser solid, sama seperti Friends. */
@Composable
internal fun SlideInPage(
    open: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val offset = remember { Animatable(1f) }
    var present by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) present = true
        val goal = if (open) 0f else 1f
        if (reduce) offset.snapTo(goal) else offset.animateTo(goal, tween(260, easing = FastOutSlowInEasing))
        if (!open) present = false
    }
    if (!open && !present) return
    val density = LocalDensity.current
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let {
                it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(it, false)
                it.setDimAmount(0f)
                it.setWindowAnimations(0)
            }
        }
        CompositionLocalProvider(LocalDensity provides density) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = offset.value * size.width }) { content() }
        }
    }
}
