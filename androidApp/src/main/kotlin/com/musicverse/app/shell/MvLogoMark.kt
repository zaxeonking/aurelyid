package com.musicverse.app.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.splash.SplashSpec
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/** Logo Aurely: huruf A + equalizer, digambar dengan Canvas sehingga warnanya mengikuti tema (aksen). */
@Composable
fun MvLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    /** Non-null = logo bisa diketuk (dipakai untuk kembali ke Beranda); null = hiasan saja. */
    onClick: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val accent = c.accent
    // Area ketuk bulat (klip + riak) ada di lapisan terpisah di BAWAH gambar. Gambar sendiri tidak boleh ikut diklip
    // lingkaran: titik coral di pojok kanan-atas berada tepat di tepi lingkaran dan akan terpotong setengah.
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val description = stringResource(R.string.nav_home)
    Box(modifier.then(if (onClick != null) Modifier.mvPressScale(source) else Modifier).size(size)) {
        if (onClick != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .mvClickable(source, true, onClick)
                    .semantics { contentDescription = description; role = Role.Button },
            )
        }
        Canvas(Modifier.matchParentSize()) {
            val side = this.size.minDimension
            drawPath(SplashSpec.letterA(side), accent, style = SplashSpec.AStyle(side))
            for (b in SplashSpec.Bars) {
                drawRoundRect(accent, Offset(side * b.left, side * b.top), Size(side * b.width, side * b.height), CornerRadius(side * b.width / 2f))
            }
        }
    }
}

/** Nama aplikasi dua bobot: awalan tebal, sisanya biasa ("Music" + "Verse"). Pemisahnya huruf kapital kedua. */
@Composable
fun MvWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 22.sp,
) {
    val c = MvTheme.colors
    val name = stringResource(R.string.app_name)
    val cut = name.indices.firstOrNull { it > 0 && name[it].isUpperCase() } ?: name.length
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name.substring(0, cut)) }
            withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(name.substring(cut)) }
        }
    BasicText(
        text = text,
        modifier = modifier,
        style = MvTheme.type.sectionTitle.copy(fontSize = fontSize, lineHeight = 1.em, color = c.ink, letterSpacing = (-0.4).sp),
        maxLines = 1,
    )
}
