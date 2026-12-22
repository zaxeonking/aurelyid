package id.my.aurely.app.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex

fun Modifier.pinOnScroll(scroll: ScrollState): Modifier =
    zIndex(1f).graphicsLayer { translationY = scroll.value.toFloat() }

fun Modifier.unpinOnScroll(scroll: ScrollState): Modifier = graphicsLayer { translationY = -scroll.value.toFloat() }
