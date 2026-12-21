package com.musicverse.app.shell

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Pelapor posisi gulir SEBENARNYA dari halaman ke shell. Shell menebak jarak gulir dari aliran nested-scroll
 * (`nextPageOffset`); tebakan itu bisa melenceng (konten dimuat belakangan, gulir lewat kode), sehingga disc mini
 * player kadang tidak kembali jadi kartu walau halaman sudah di atas ("nyangkut"). Halaman yang tahu posisi aslinya
 * (mis. Beranda lewat `LazyListState`) memanggil [reportNearTop] begitu ia masuk ke zona dekat-atas; shell lalu
 * mengoreksi tebakannya dan melepas disc-gulir.
 */
@Stable
class PageScrollProbe {
    var topTick by mutableIntStateOf(0)
        private set

    fun reportNearTop() {
        topTick++
    }
}

val LocalPageScrollProbe = staticCompositionLocalOf<PageScrollProbe?> { null }
