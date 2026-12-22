package id.my.aurely.app.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Immutable
class MvFontFamilies(val display: FontFamily, val body: FontFamily) {
    companion object {
        val System = MvFontFamilies(display = FontFamily.SansSerif, body = FontFamily.SansSerif)
    }
}

@Immutable
class MvShapes(factor: Float) {
    val control: Shape = CircleShape
    val surface: Shape = RoundedCornerShape((8 * factor).dp)
    val thumb: Shape = RoundedCornerShape((6 * factor).dp)
    val row: Shape = thumb
    val rowLarge: Shape = RoundedCornerShape((12 * factor).dp)
    val card: Shape = RoundedCornerShape((24 * factor).dp)
    val sheet: Shape = RoundedCornerShape(topStart = (16 * factor).dp, topEnd = (16 * factor).dp)
    val sheetRadius: Dp = (16 * factor).dp

    fun leaf(large: Dp, small: Dp): Shape =
        RoundedCornerShape(topStart = large, topEnd = small, bottomEnd = large, bottomStart = small)
}

@Immutable
class MvDims(val touch: Dp) {
    val gutter: Dp = 16.dp
    val chipHeight: Dp = 40.dp
    val buttonHeightLarge: Dp = 48.dp
    val coverRow: Dp = 48.dp
    val iconSmall: Dp = 16.dp
    val icon: Dp = 20.dp
    val iconLarge: Dp = 24.dp
    val roundActionPrimary: Dp = 56.dp
}

@Immutable
class MvMotion(val reduce: Boolean) {
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val hero = CubicBezierEasing(0.22f, 0.68f, 0f, 1f)
    val spring = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val sheet = CubicBezierEasing(0.18f, 0.72f, 0f, 1f)

    val quickMs = 120
    val standardMs = 190
    val emphasizedMs = 250
    val surfaceMs = 320

    fun ms(base: Int): Int = if (reduce) 0 else base

    fun <T> spatial(): SpringSpec<T> = spring(dampingRatio = 0.88f, stiffness = 300f)

    fun <T> effects(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 480f)

    fun <T> spatialFast(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 1400f)

    fun <T> effectsFast(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 3800f)

    fun placement(): SpringSpec<IntOffset> =
        spring(dampingRatio = 0.9f, stiffness = 700f, visibilityThreshold = IntOffset.VisibilityThreshold)
}

@Immutable
class MvType(fonts: MvFontFamilies) {
    private val d = fonts.display
    private val b = fonts.body

    val pageTitle =
        TextStyle(fontFamily = d, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.025).em, lineHeight = 36.sp)
    val settingsTitle = TextStyle(fontFamily = b, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp)
    val homeSection =
        TextStyle(
            fontFamily = d,
            fontSize = 25.6.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.03).em,
            lineHeight = 1.05.em,
        )
    val sectionTitle =
        TextStyle(fontFamily = d, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em, lineHeight = 28.sp)
    val emptyTitle = TextStyle(fontFamily = d, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
    val cardTitle = TextStyle(fontFamily = d, fontSize = 15.2.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em)
    val rank = TextStyle(fontFamily = d, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    val rowTitleHome = TextStyle(fontFamily = d, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.025).em, lineHeight = 24.sp)
    val rowTitle = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp)
    val body = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp)
    val bodyLarge = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp)
    val bodyMedium = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val buttonLarge = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
    val caption = TextStyle(fontFamily = b, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    val micro = TextStyle(fontFamily = b, fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 15.sp)
    val label = TextStyle(fontFamily = b, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    val tabular = TextStyle(fontFamily = b, fontSize = 14.sp, fontFeatureSettings = "tnum", lineHeight = 20.sp)
}
