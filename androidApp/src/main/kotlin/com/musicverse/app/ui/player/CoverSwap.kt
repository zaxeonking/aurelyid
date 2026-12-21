package com.musicverse.app.ui.player

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.musicverse.app.designsystem.MvTheme

/** Kekakuan pegas geser sampul (omega 18, sama dengan Mochy). */
internal const val COVER_STIFFNESS = 324f

/** Berapa lama tanda "mundur" berlaku sejak tombol Sebelumnya ditekan (lagu baru biasanya tiba < 1 dtk kemudian). */
private const val BACK_WINDOW_MS = 1_500L

/**
 * Arah geser sampul saat lagu berganti, dipakai SEMUA tempat sampul (mini player, pemutar penuh, thumbnail lirik) supaya
 * serempak dan searah. Maju (Berikutnya, lanjut otomatis, pilih dari antrean) = sampul baru masuk dari kanan; mundur
 * (Sebelumnya yang benar-benar pindah lagu) = dari kiri. Cukup tanda waktu: tidak perlu direset.
 */
object CoverSlide {
    @Volatile
    private var backUntil = 0L

    fun markPrevious() {
        backUntil = SystemClock.uptimeMillis() + BACK_WINDOW_MS
    }

    fun markNext() {
        backUntil = 0L
    }

    /** 1 = maju (sampul baru dari kanan), -1 = mundur (dari kiri). */
    fun dir(): Int = if (SystemClock.uptimeMillis() < backUntil) -1 else 1
}

/**
 * Pergantian sampul saat lagu berganti, gaya Mochy `SongCarousel`: sampul lama dan baru berderet selebar penuh dan
 * bergeser bersama (pegas teredam kritis, tanpa pudar/skala). Isi ([content]) boleh memuat sampul diam + video/Canvas:
 * Canvas lama ikut keluar sambil tetap bergerak, Canvas baru masuk bersama sampulnya.
 *
 * [key] = identitas lagu; [dragX] = geseran jari yang diikuti kedua sampul (pemutar penuh). Lambda isi tiap kunci
 * disimpan supaya sampul lama tetap tergambar selagi keluar. Isi sebuah kunci yang berubah belakangan (mis. Canvas baru
 * ketemu setelah lagu tampil) diteruskan lewat state per kunci, jadi sampul yang sudah tampil ikut diperbarui tanpa
 * menyentuh sampul yang sedang keluar. Kurangi-gerakan: ganti langsung.
 */
@Composable
internal fun CoverSwap(
    key: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    dir: () -> Int = CoverSlide::dir,
    dragX: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val slots = remember { HashMap<String, MutableState<@Composable BoxScope.() -> Unit>>() }
    val latest = remember { HashMap<String, @Composable BoxScope.() -> Unit>() }
    val order = remember { ArrayList<String>() }
    if (order.lastOrNull() != key) {
        order.remove(key)
        order.add(key)
        while (order.size > 3) {
            val old = order.removeAt(0)
            slots.remove(old)
            latest.remove(old)
        }
    }
    val slot = slots.getOrPut(key) { mutableStateOf(content) }
    // Dibandingkan lewat peta biasa (bukan membaca state) supaya komposisi ini tidak berlangganan ke state yang ia tulis sendiri.
    if (latest[key] !== content) {
        latest[key] = content
        slot.value = content
    }
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = {
            if (reduce) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val d = dir()
                slideInHorizontally(spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { it * d } togetherWith
                    slideOutHorizontally(spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { -it * d }
            }
        },
        label = "coverSwap",
    ) { k ->
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = dragX() }) { slots[k]?.value?.invoke(this) }
    }
}
