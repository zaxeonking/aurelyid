package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.mvTap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvNoticePill
import com.musicverse.app.designsystem.MvTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import kotlinx.coroutines.delay

private const val NOTICE_MS = 5_000L

/** Pil pesan (dipasang di [com.musicverse.app.designsystem.MvTopNotice]) dengan "Urungkan" bila bisa; hilang sendiri setelah 5 dtk ([onDismiss]). */
@Composable
fun NoticeBar(
    posted: PostedNotice,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(posted.seq) {
        delay(NOTICE_MS)
        onDismiss()
    }
    val c = MvTheme.colors
    MvNoticePill(modifier) {
        BasicText(
            libraryNoticeText(posted.notice),
            style = MvTheme.type.bodyMedium.copy(color = Color.White),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (posted.notice.undoable) {
            BasicText(
                stringResource(R.string.action_undo),
                style = MvTheme.type.bodyMedium.copy(color = c.accent),
                modifier = Modifier.mvTap(onClick = onUndo).padding(vertical = 8.dp),
            )
        }
    }
}
