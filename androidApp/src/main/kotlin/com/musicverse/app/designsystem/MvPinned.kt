package com.musicverse.app.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex

/**
 * Menempelkan anak langsung sebuah `Column(verticalScroll)` di tepi atas area gulir: digeser sebesar gulir (fase gambar,
 * tanpa komposisi ulang) dan digambar di atas saudaranya. Dipakai tombol kembali supaya ikut turun saat halaman digulir.
 * Anak harus berada di dalam batas Column isi (bukan di dalam pembungkus kecil), kalau tidak sentuhannya tidak sampai.
 */
fun Modifier.pinOnScroll(scroll: ScrollState): Modifier =
    zIndex(1f).graphicsLayer { translationY = scroll.value.toFloat() }

/** Pasangan [pinOnScroll] untuk anak pembungkus yang ikut tergeser tetapi tidak boleh ikut menempel (mis. judul). */
fun Modifier.unpinOnScroll(scroll: ScrollState): Modifier = graphicsLayer { translationY = -scroll.value.toFloat() }
