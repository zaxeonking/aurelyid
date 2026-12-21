package com.musicverse.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import kotlinx.coroutines.delay

/**
 * Teks yang bergantian antar [texts] dengan animasi ketik: teks pertama langsung tampil utuh, ditahan [holdMs],
 * dihapus huruf demi huruf, lalu teks berikutnya diketik; berulang terus. Kursor tipis hanya tampak saat mengetik/
 * menghapus. Bila hanya satu teks atau "kurangi gerakan" aktif, tidak ada animasi huruf (ganti teks langsung).
 * TalkBack membaca semua teks sekaligus, bukan huruf demi huruf.
 */
@Composable
fun AlternatingTypeText(
    texts: List<String>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    holdMs: Long = 3200,
    typeMs: Long = 55,
    eraseMs: Long = 28,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    var shown by remember { mutableStateOf(texts.firstOrNull().orEmpty()) }
    var animating by remember { mutableStateOf(false) }
    LaunchedEffect(texts, reduce) {
        shown = texts.firstOrNull().orEmpty()
        animating = false
        if (texts.size < 2) return@LaunchedEffect
        var i = 0
        while (true) {
            delay(holdMs)
            val next = texts[(i + 1) % texts.size]
            if (reduce) {
                shown = next
            } else {
                animating = true
                while (shown.isNotEmpty()) {
                    shown = shown.dropLast(1)
                    delay(eraseMs)
                }
                delay(180)
                for (n in 1..next.length) {
                    shown = next.take(n)
                    delay(typeMs)
                }
                animating = false
            }
            i = (i + 1) % texts.size
        }
    }
    Row(
        modifier.clearAndSetSemantics { contentDescription = texts.joinToString(", ") },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(shown, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier)
        if (animating) {
            Box(Modifier.width(1.5.dp).height(13.dp).background(c.inkMuted))
        }
    }
}
