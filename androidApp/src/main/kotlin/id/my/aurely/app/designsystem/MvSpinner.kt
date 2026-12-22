package id.my.aurely.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun MvSpinner(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val dot = (size * 0.24f).coerceIn(3.dp, 9.dp)
    MvLoadingDots(modifier = modifier, dot = dot, gap = dot * 0.8f, color = color)
}
