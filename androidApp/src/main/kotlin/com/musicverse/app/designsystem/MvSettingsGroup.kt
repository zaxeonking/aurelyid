package com.musicverse.app.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** true = baris ada di dalam [MvSettingsGroup], jadi tidak menggambar kartunya sendiri. */
internal val LocalMvGrouped = compositionLocalOf { false }

/** Satu kartu berisi beberapa baris pengaturan, dengan label kecil opsional di atasnya. */
@Composable
fun MvSettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            BasicText(
                title,
                style = MvTheme.type.button.copy(color = MvTheme.colors.inkMuted),
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        val shape = MvTheme.shapes.surface
        Column(Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, shape).clip(shape).padding(vertical = 4.dp)) {
            CompositionLocalProvider(LocalMvGrouped provides true) { content() }
        }
    }
}
