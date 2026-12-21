package com.musicverse.app.ui.player

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.musicverse.shared.home.splitArtists

/**
 * Baris artis di pemutar penuh yang bisa ditekan: menekan nama membuka halaman artis itu ([onOpenArtist] menerima nama
 * ASLI, bukan yang sudah huruf besar). Lagu dengan beberapa artis ("A, B") ditampilkan satu baris; yang ditekan adalah
 * nama di bawah jari (menekan koma/spasi memilih nama terdekat di kirinya). Teks tetap satu baris + elipsis.
 */
@Composable
internal fun PlayerArtistLine(
    artist: String,
    style: TextStyle,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    uppercase: Boolean = false,
) {
    val names = remember(artist) { splitArtists(artist).ifEmpty { listOf(artist) } }
    // Rentang tiap nama dihitung dari teks yang DITAMPILKAN (huruf besar bisa mengubah panjang, mis. "ß").
    val shown = remember(names, uppercase) { names.map { if (uppercase) it.uppercase() else it } }
    val text = remember(shown) { shown.joinToString(", ") }
    val ends =
        remember(shown) {
            var start = 0
            shown.map { n -> (start + n.length).also { start += n.length + 2 } }
        }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier =
            modifier
                .pointerInput(names, ends) {
                    detectTapGestures { pos ->
                        val l = layout ?: return@detectTapGestures
                        val offset = l.getOffsetForPosition(pos)
                        val i = ends.indexOfFirst { offset <= it + 1 }.let { if (it < 0) names.lastIndex else it }
                        onOpenArtist(names[i])
                    }
                }.semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick {
                        onOpenArtist(names.first())
                        true
                    }
                },
    )
}
