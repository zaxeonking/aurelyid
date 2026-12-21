package com.musicverse.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Penanda "ada WebView hidup di halaman". WebView (layar login Spotify/YouTube) digambar lewat fungsi native di
 * RenderNode-nya sendiri; kalau induknya direkam ke `GraphicsLayer` (sumber blur kaca) atau dibungkus lapisan
 * `Offscreen` + `DstIn` (fade tepi atas), hasilnya kotak putih kepotong lalu hilang. Selama [active], shell
 * melewati kedua lapisan itu dan menggambar halaman langsung.
 */
object MvWebHost {
    private var count by mutableIntStateOf(0)
    val active: Boolean get() = count > 0

    internal fun enter() {
        count++
    }

    internal fun leave() {
        if (count > 0) count--
    }
}

/** Panggil di komposabel yang memuat WebView; menandai [MvWebHost.active] selama komposabel itu ada. */
@Composable
fun MvWebHostEffect() {
    DisposableEffect(Unit) {
        MvWebHost.enter()
        onDispose { MvWebHost.leave() }
    }
}
