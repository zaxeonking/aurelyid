package com.musicverse.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Indikator memuat di seluruh app: animasi tiga titik yang sama dengan Beranda ([MvLoadingDots]), bukan lagi busur berputar
 * (permintaan 20 Des 2026). Tanda tangan lama dipertahankan supaya semua pemanggil (tombol [MvButton] `loading`, mini
 * player, unduhan, Together, dst.) otomatis ikut. [size] = lebar kira-kira indikator; titik diskalakan darinya dan dibatasi
 * 3..9 dp supaya tidak terlalu kecil di tombol atau terlalu besar di layar penuh. Kurangi-gerakan = tiga titik diam.
 */
@Composable
fun MvSpinner(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val dot = (size * 0.24f).coerceIn(3.dp, 9.dp)
    MvLoadingDots(modifier = modifier, dot = dot, gap = dot * 0.8f, color = color)
}
