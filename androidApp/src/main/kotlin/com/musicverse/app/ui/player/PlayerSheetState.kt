package com.musicverse.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.musicverse.shared.playerui.SHEET_SPRING_OMEGA
import com.musicverse.shared.playerui.clamp01
import com.musicverse.shared.playerui.sheetOffsetY

/**
 * Satu angka [progress] untuk perpindahan mini player <-> pemutar penuh (padanan `services/playerSheet.ts`): 0 = mini,
 * 1 = penuh. Diseret = mengikuti jari 1:1 ([dragTo], tanpa animasi perantara); dilepas = pegas teredam kritis yang
 * mewarisi kecepatan jari ([settle]). Pembaca ([FullPlayerLayer]) menerjemahkannya ke `graphicsLayer` di fase gambar,
 * jadi progres tidak merekomposisi layar dan tidak menyentuh logika audio.
 *
 * [held] = lapisan pemutar penuh dipasang karena seretan dari mini player (belum ada entri overlay di navigasi);
 * selama itu ia tampil tetapi tidak interaktif (legacy `holdSheet`).
 */
@Stable
class PlayerSheetState {
    private val animatable = Animatable(0f)
    private var dragValue by mutableFloatStateOf(0f)
    private var dragging by mutableStateOf(false)

    /** Progres terkini 0..1. Baca dari lambda `graphicsLayer`/`offset`, bukan dari badan komposisi. */
    val progress: Float get() = if (dragging) dragValue else animatable.value

    /** `true` bila tidak sedang diseret dan tidak ada pegas yang berjalan (progres diam di tempat). */
    val isIdle: Boolean get() = !dragging && !animatable.isRunning

    /** `true` selama pegas transisi mini <-> penuh berjalan; gestur baru tidak boleh menyela sampai selesai. */
    val isAnimating: Boolean get() = animatable.isRunning

    /** Jarak tempuh lapisan (px) antara posisi mini dan penuh; diukur di awal gestur. */
    var travelPx: Float by mutableFloatStateOf(0f)

    var held: Boolean by mutableStateOf(false)

    /** Jarak tempuh cadangan (shell) dipakai bila [travelPx] belum diukur. */
    var fallbackTravelPx: Float = 0f

    /** Geser vertikal lapisan pemutar penuh saat ini (px); rumus sama dengan `graphicsLayer` shell. */
    fun layerOffsetY(): Float = sheetOffsetY(progress, if (travelPx > 0f) travelPx else fallbackTravelPx)

    /**
     * Kotak sampul untuk animasi "terbang" (D23-6). [miniCover]: kotak sampul mini di jendela (px), dilaporkan mini
     * player; `null` = tidak tampil (menciut/tersembunyi), sampul penuh memudar masuk saja. [fullCover]: kotak
     * sampul penuh di jendela PADA lapisan tanpa geseran (dilaporkan pemutar penuh). Hanya dibaca di fase gambar.
     */
    var miniCover: Rect? = null

    /**
     * Warna latar kartu mini SAAT INI (sudah diturunkan dari sampul, setelah animasinya). Dipakai kotak morph pemutar penuh sebagai
     * warna awalnya, supaya saat kartu asli disembunyikan (serah-terima) warnanya tidak melompat dari warna sampul ke abu-abu
     * permukaan tema, lalu kembali ke warna sampul begitu kartu muncul lagi. null = tidak ada kartu / belum dilaporkan.
     */
    var miniFill: androidx.compose.ui.graphics.Color? = null
    var fullCover: Rect? = null

    /**
     * Kotak kartu mini di jendela (px), dilaporkan [MvMiniDock]; `null` bila mini bukan kartu (disc/tersembunyi).
     * Lapisan pemutar penuh morph dari/ke kotak ini (`sheetMorph`). Hanya dibaca di fase gambar.
     */
    var miniCard: Rect? = null

    /** Radius sudut seragam (dp) kartu asal morph bila BUKAN kartu mini bawaan (mis. pemutar ringkas room Together); null = bentuk daun mini. */
    var miniCornerDp: Float? = null

    /**
     * Isi kartu mini tanpa permukaan, dipasang [MvMiniDock]. Lapisan pemutar penuh menggambarnya di puncak kotak morph
     * supaya judul dan tombol ikut terbawa naik lalu memudar.
     */
    var miniGhost: (@Composable () -> Unit)? by mutableStateOf(null)

    /** Pegas penutup sedang berjalan: efek buka tidak boleh membalikkannya. */
    var closing: Boolean by mutableStateOf(false)

    /** Dari event sentuh (thread utama, bukan suspend). */
    fun dragTo(value: Float) {
        dragValue = clamp01(value)
        dragging = true
    }

    /**
     * Lanjutkan ke [target] (0 atau 1) dengan [velocity] progres/dtk dari posisi seretan terakhir. Pegas:
     * `dampingRatio` 1 (kritis), kekakuan `omega^2` = 256 (omega 16, mengendap +-350 ms), ambang selesai 0,0015.
     * [reduceMotion] = loncat langsung.
     */
    suspend fun settle(
        target: Float,
        velocity: Float = 0f,
        reduceMotion: Boolean = false,
    ) {
        animatable.snapTo(progress)
        dragging = false
        if (reduceMotion) {
            animatable.snapTo(target)
            return
        }
        animatable.animateTo(
            targetValue = target,
            animationSpec =
                // Acuan Mochy `MochyMotion.PlayerSheetDp`: 0,94 / 240 (hampir kritis, mendarat lembut tanpa ekor lamban).
                spring(
                    dampingRatio = 0.94f,
                    stiffness = 240f,
                    visibilityThreshold = 0.0015f,
                ),
            initialVelocity = velocity,
        )
    }

    /** Loncat tanpa animasi (mis. layar ditutup dari luar). */
    suspend fun jumpTo(value: Float) {
        dragging = false
        animatable.snapTo(clamp01(value))
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState = remember { PlayerSheetState() }
